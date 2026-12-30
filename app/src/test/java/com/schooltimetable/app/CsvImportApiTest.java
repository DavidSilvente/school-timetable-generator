package com.schooltimetable.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class CsvImportApiTest extends ApiTest {

  private static final Map<String, String> FILES = new LinkedHashMap<>();

  static {
    FILES.put("days.csv", "name\nLunes\nMartes\n");
    FILES.put("periods.csv", "label;breakAfter\n1.ª;false\n2.ª;true\n");
    FILES.put(
        "teachers.csv", "id;name;unavailable;undesired\nT1;Ana;Lunes 1.ª|Martes 2.ª;Lunes 2.ª\n");
    FILES.put(
        "studentSets.csv",
        "id;name;size;parentId;division\n1A;1º ESO A;25;;\n1A-fr;Francés;10;1A;idioma\n");
    FILES.put("rooms.csv", "id;name;capacity;type\nLAB1;Laboratorio 1;30;lab\n");
    FILES.put("subjects.csv", "id;name\nMAT;Matemáticas\n");
    FILES.put(
        "lessons.csv",
        """
        id;subjectId;teacherIds;studentSetIds;sessionLengths;roomType
        L1;MAT;T1;1A;2|1;lab
        L2;MAT;T1;1A-fr;1;
        """);
    FILES.put("blocks.csv", "id;lessonIds\n");
  }

  private static final class Upload {
    private final String filename;
    private final byte[] content;

    Upload(String filename, byte[] content) {
      this.filename = filename;
      this.content = content;
    }
  }

  @Test
  void importsCsvFilesAsTheDocumentAJsonImportStores() throws Exception {
    HttpResponse<String> created = upload("  IES Peñón  ", uploads(FILES));

    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    String id = tree(created).get("id").asString();
    assertThat(tree(created).get("name").asString()).isEqualTo("IES Peñón");
    assertThat(created.headers().firstValue("Location")).hasValue("/api/problems/" + id);
    String json =
        """
        {"name": "IES Peñón",
         "grid": {"days": ["Lunes", "Martes"],
                  "periods": [{"label": "1.ª", "breakAfter": false}, {"label": "2.ª", "breakAfter": true}]},
         "teachers": [{"id": "T1", "name": "Ana",
                       "unavailable": [{"day": 0, "period": 0}, {"day": 1, "period": 1}],
                       "undesired": [{"day": 0, "period": 1}]}],
         "studentSets": [{"id": "1A", "name": "1º ESO A", "size": 25},
                         {"id": "1A-fr", "name": "Francés", "size": 10, "parentId": "1A", "division": "idioma"}],
         "rooms": [{"id": "LAB1", "name": "Laboratorio 1", "capacity": 30, "type": "lab"}],
         "subjects": [{"id": "MAT", "name": "Matemáticas"}],
         "lessons": [{"id": "L1", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1A"],
                      "sessionLengths": [2, 1], "roomType": "lab"},
                     {"id": "L2", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1A-fr"],
                      "sessionLengths": [1]}]}
        """;
    assertThat(document(id)).isEqualTo(documentOfJsonImport(json));
  }

  @Test
  void theSampleCsvSetStoresTheSameDocumentAsTheSampleJson() throws Exception {
    List<Upload> files = new ArrayList<>();
    try (var paths = Files.list(Path.of("../samples/ies-pequeno-csv"))) {
      for (Path path : paths.sorted().toList()) {
        files.add(new Upload(path.getFileName().toString(), Files.readAllBytes(path)));
      }
    }
    // Weights are not part of the CSV import, so the JSON is imported without them.
    var sample =
        (ObjectNode) JSON.readTree(Files.readString(Path.of("../samples/ies-pequeno.json")));
    sample.remove("weights");

    HttpResponse<String> created = upload("IES Pequeño", files);

    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    assertThat(document(tree(created).get("id").asString()))
        .isEqualTo(documentOfJsonImport(sample.toString()));
  }

  @Test
  void readsSpreadsheetExportsAndIgnoresFileNameCaseAndColumnOrder() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.remove("rooms.csv");
    files.remove("blocks.csv");
    files.remove("subjects.csv");
    files.put("SUBJECTS.CSV", "﻿name;id\r\n\"Mates; \"\"avanzadas\"\"\";MAT\r\n;\r\n\r\n");
    files.put("lessons.csv", files.get("lessons.csv").replace(";lab\n", ";\n"));

    HttpResponse<String> created = upload("IES", uploads(files));

    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    JsonNode document = document(tree(created).get("id").asString());
    assertThat(document.at("/subjects/0/id").asString()).isEqualTo("MAT");
    assertThat(document.at("/subjects/0/name").asString()).isEqualTo("Mates; \"avanzadas\"");
    assertThat(document.get("rooms").size()).isZero();
    assertThat(document.get("blocks").size()).isZero();
    assertThat(document.at("/lessons/0").has("roomType")).isFalse();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '%',
      quoteCharacter = '~',
      textBlock =
          """
          lessons.csv % L2;MAT % L2;MAT2 % lessons.csv, línea 3: la materia «MAT2» no existe.
          lessons.csv % MAT;T1;1A-fr % MAT;T1|T9;1A-fr % lessons.csv, línea 3: el profesor «T9» no existe.
          lessons.csv % T1;1A-fr % T1;1Z % lessons.csv, línea 3: el grupo «1Z» no existe.
          studentSets.csv % 10;1A % 10;9Z % studentSets.csv, línea 3: el grupo padre «9Z» no existe.
          blocks.csv % id;lessonIds % ~id;lessonIds
          B1;L1|L9~ % blocks.csv, línea 2: la carga «L9» no existe.
          lessons.csv % 1;\\n % 1\\n % lessons.csv, línea 3: hay 5 columnas y la cabecera tiene 6.
          studentSets.csv % 25 % muchos % studentSets.csv, línea 2: la columna «size» debe ser un número entero, no «muchos».
          rooms.csv % 30 % 30.5 % rooms.csv, línea 2: la columna «capacity» debe ser un número entero, no «30.5».
          lessons.csv % 2|1 % 2|x % lessons.csv, línea 2: la columna «sessionLengths» debe ser un número entero, no «x».
          periods.csv % true % sí % periods.csv, línea 3: la columna «breakAfter» debe ser true o false, no «sí».
          teachers.csv % ;Ana; % ;; % teachers.csv, línea 2: falta el valor de la columna «name».
          teachers.csv % Martes 2.ª % Domingo 2.ª % teachers.csv, línea 2: el día «Domingo» no existe.
          teachers.csv % ;Lunes 2.ª % ;Lunes 9.ª % teachers.csv, línea 2: el periodo «9.ª» no existe.
          teachers.csv % ;Lunes 2.ª % ;Lunes % teachers.csv, línea 2: la franja «Lunes» no tiene la forma «día periodo».
          days.csv % Martes % Lunes % days.csv, línea 3: el día «Lunes» está repetido.
          periods.csv % 2.ª % 1.ª % periods.csv, línea 3: el periodo «1.ª» está repetido.
          studentSets.csv % 1A-fr % 1A % studentSets.csv, línea 3: el identificador «1A» está repetido.
          lessons.csv % L2; % L1; % lessons.csv, línea 3: el identificador «L1» está repetido.
          rooms.csv % type % floor % rooms.csv, línea 1: columna desconocida «floor».
          rooms.csv % ;type % ~~ % rooms.csv, línea 1: falta la columna «type».
          subjects.csv % id;name % id;name;id % subjects.csv, línea 1: la columna «id» está repetida.
          subjects.csv % Matemáticas % "Matemáticas % subjects.csv, línea 2: las comillas no están bien cerradas.
          subjects.csv % Matemáticas % "Mate"máticas % subjects.csv, línea 2: las comillas no están bien cerradas.
          studentSets.csv % 25 % 0 % studentSets.csv, línea 2: Grupo 1A: el tamaño debe ser mayor que cero.
          blocks.csv % id;lessonIds % ~id;lessonIds
          B1;L1|L2~ % blocks.csv, línea 2: Bloque B1: la duración de las sesiones de la carga «L2» no coincide con la de las demás.
          """)
  void anInvalidFileIsRejectedWithItsLineAndNothingIsStored(
      String file, String from, String to, String detail) throws Exception {
    // A text block row cannot hold a line break, so it is written as \n.
    String target = from.replace("\\n", "\n");
    Map<String, String> files = new LinkedHashMap<>(FILES);
    assertThat(files.get(file)).contains(target);
    files.put(file, files.get(file).replace(target, to == null ? "" : to.replace("\\n", "\n")));

    assertRejected(uploads(files), detail);
  }

  @ParameterizedTest
  @CsvSource({"cross-site", "same-site"})
  void anImportFromAnotherSiteIsForbiddenAndNothingIsStored(String site) throws Exception {
    int before = problemCount();

    var response = send(uploadRequest("IES", uploads(FILES)).header("Sec-Fetch-Site", site));

    ProblemApiTest.assertProblem(
        response, 403, "Prohibido", "No se permite importar desde otro sitio.");
    assertThat(tree(response).get("detail").asString())
        .isEqualTo("No se permite importar desde otro sitio.");
    assertThat(problemCount()).isEqualTo(before);
  }

  @ParameterizedTest
  @CsvSource({"same-origin", "none"})
  void anImportFromTheApplicationItselfIsAccepted(String site) throws Exception {
    var response = send(uploadRequest("IES", uploads(FILES)).header("Sec-Fetch-Site", site));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
  }

  @Test
  void theJsonImportIgnoresTheSite() throws Exception {
    var response =
        send(
            request("/api/problems")
                .header("Content-Type", "application/json")
                .header("Sec-Fetch-Site", "cross-site")
                .POST(BodyPublishers.ofString(PROBLEM)));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
  }

  @Test
  void anotherContentTypeIsToldBothImportTypesOnlyWhereBothAreAccepted() throws Exception {
    var imported =
        send(
            request("/api/problems")
                .header("Content-Type", "text/plain")
                .POST(BodyPublishers.ofString(PROBLEM)));
    var pinned =
        send(
            request("/api/problems/" + importProblem() + "/pins/L1/0")
                .header("Content-Type", "text/plain")
                .PUT(BodyPublishers.ofString("{}")));

    assertThat(imported.statusCode()).isEqualTo(415);
    assertThat(tree(imported).get("detail").asString())
        .isEqualTo("El cuerpo debe enviarse como application/json o multipart/form-data.");
    assertThat(pinned.statusCode()).isEqualTo(415);
    assertThat(tree(pinned).get("detail").asString())
        .isEqualTo("El cuerpo debe enviarse como application/json.");
  }

  @Test
  void anEngineErrorWithoutARowKeepsItsMessage() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("days.csv", "name\n");
    files.put("teachers.csv", "id;name\nT1;Ana\n");

    assertRejected(uploads(files), "Rejilla horaria: no hay ningún día.");
  }

  @Test
  void anUnknownFileNameIsRejected() throws Exception {
    List<Upload> files = uploads(FILES);
    for (int i = 1; i <= 5; i++) {
      files.add(
          new Upload("profesores" + i + ".csv", "id;name\n".getBytes(StandardCharsets.UTF_8)));
    }

    assertRejected(files, "profesores1.csv: nombre de archivo desconocido.");
  }

  @Test
  void aMissingRequiredFileIsRejected() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.remove("lessons.csv");

    assertRejected(uploads(files), "lessons.csv: falta este archivo obligatorio.");
    assertRejected(List.of(), "days.csv: falta este archivo obligatorio.");
  }

  @Test
  void aDuplicatedFileIsRejected() throws Exception {
    List<Upload> files = uploads(FILES);
    files.add(new Upload("Days.csv", "name\nLunes\n".getBytes(StandardCharsets.UTF_8)));

    assertRejected(files, "days.csv: el archivo está repetido.");
  }

  @Test
  void aFileThatIsNotUtf8IsRejected() throws Exception {
    List<Upload> files = uploads(FILES);
    files.set(
        2,
        new Upload("teachers.csv", "id;name\nT1;Begoña\n".getBytes(StandardCharsets.ISO_8859_1)));

    assertRejected(files, "teachers.csv: el archivo no está codificado en UTF-8.");
  }

  @Test
  void theNameIsRequiredAndAtMostAHundredCharacters() throws Exception {
    int before = problemCount();

    for (String name : new String[] {null, "   "}) {
      ProblemApiTest.assertProblem(
          upload(name, uploads(FILES)),
          400,
          "Petición no válida",
          "Falta el campo obligatorio name.");
    }
    var tooLong = upload("a".repeat(101), uploads(FILES));
    assertThat(tree(tooLong).get("detail").asString())
        .isEqualTo("El nombre no puede tener más de 100 caracteres.");
    assertThat(tooLong.statusCode()).isEqualTo(400);
    assertThat(problemCount()).isEqualTo(before);
    assertThat(upload(" " + "a".repeat(100) + " ", uploads(FILES)).statusCode()).isEqualTo(201);
  }

  @Test
  void filesUpToFiveMegabytesAreRead() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("subjects.csv", files.get("subjects.csv") + "\n".repeat(4_900_000));

    assertThat(upload("IES", uploads(files)).statusCode()).isEqualTo(201);
  }

  @Test
  void aChunkedUploadOfMoreThanFiveMegabytesIsRejectedAndNothingIsStored() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("subjects.csv", files.get("subjects.csv") + "\n".repeat(5 * 1024 * 1024));
    byte[] body = multipartBody("IES", uploads(files));
    int before = problemCount();

    var response =
        send(
            request("/api/problems")
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))));

    ProblemApiTest.assertProblem(
        response, 413, "Petición demasiado grande", "La petición supera el tamaño máximo de 5 MB.");
    assertThat(problemCount()).isEqualTo(before);
  }

  @Test
  void aChunkedUploadIsImported() throws Exception {
    byte[] body = multipartBody("IES", uploads(FILES));

    var response =
        send(
            request("/api/problems")
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))));

    assertThat(response.statusCode()).isEqualTo(201);
  }

  @Test
  void moreThanFiveMegabytesIsRejectedAndNothingIsStored() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("subjects.csv", files.get("subjects.csv") + "\n".repeat(5 * 1024 * 1024));
    int before = problemCount();

    var response = upload("IES", uploads(files));

    ProblemApiTest.assertProblem(
        response, 413, "Petición demasiado grande", "La petición supera el tamaño máximo de 5 MB.");
    assertThat(tree(response).get("detail").asString())
        .isEqualTo("La petición supera el tamaño máximo de 5 MB.");
    assertThat(problemCount()).isEqualTo(before);
  }

  @Test
  void filesThatTogetherExceedFiveMegabytesAreRejected() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    for (String file : new String[] {"subjects.csv", "rooms.csv"}) {
      files.put(file, files.get(file) + "\n".repeat(3 * 1024 * 1024));
    }
    int before = problemCount();

    var response = upload("IES", uploads(files));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
    assertThat(tree(response).get("detail").asString())
        .isEqualTo("La petición supera el tamaño máximo de 5 MB.");
    assertThat(problemCount()).isEqualTo(before);
  }

  /** The test JVM's heap cannot hold these if every row is kept before the first is checked. */
  @Test
  void millionsOfRowsAreRejectedAtTheFirstErrorWithoutKeepingThem() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("days.csv", "name\n" + "a\n".repeat(2_400_000));
    List<Upload> uploads = uploads(files);
    int before = problemCount();

    List<Callable<HttpResponse<String>>> requests =
        Collections.nCopies(6, () -> upload("IES", uploads));
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      for (var future : executor.invokeAll(requests)) {
        var response = future.get();
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(tree(response).get("detail").asString())
            .isEqualTo("days.csv, línea 3: el día «a» está repetido.");
      }
    }
    assertThat(problemCount()).isEqualTo(before);
  }

  @Test
  void manySlotsOfAGridWithManyDaysAreResolvedInTime() {
    var days = new StringBuilder("name\n");
    for (int day = 0; day < 50_000; day++) {
      days.append('d').append(day).append('\n');
    }
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("days.csv", days.toString());
    files.put(
        "teachers.csv",
        "id;name;unavailable\nT1;Ana;" + "d49999 1.ª|".repeat(100_000) + "d49999 9.ª\n");

    assertTimeoutPreemptively(
        Duration.ofSeconds(10),
        () -> assertRejected(uploads(files), "teachers.csv, línea 2: el periodo «9.ª» no existe."));
  }

  /** "Lunes A 1" reads as day "Lunes A" period "1" and as day "Lunes" period "A 1". */
  @Test
  void aSlotThatReadsTwoWaysTakesTheEarliestDay() throws Exception {
    Map<String, String> files = namesWithSpaces("Lunes A 1");

    var created = upload("IES", uploads(files));

    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    assertThat(document(tree(created).get("id").asString()).at("/teachers/0/unavailable"))
        .isEqualTo(JSON.readTree("[{\"day\": 0, \"period\": 0}]"));
  }

  @Test
  void anUnknownPeriodIsTheRestAfterTheLatestDayThatMatches() throws Exception {
    assertRejected(
        uploads(namesWithSpaces("Lunes A 9")),
        "teachers.csv, línea 2: el periodo «A 9» no existe.");
  }

  private static Map<String, String> namesWithSpaces(String slot) {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("days.csv", "name\nLunes A\nLunes\n");
    files.put("periods.csv", "label;breakAfter\n1;false\nA 1;false\n");
    files.put("teachers.csv", "id;name;unavailable\nT1;Ana;" + slot + "\n");
    return files;
  }

  @Test
  void allTheColumnsOfAVeryWideRowAreCounted() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("subjects.csv", "id;name\n" + ";".repeat(100_000) + "x\n");

    assertRejected(
        uploads(files), "subjects.csv, línea 2: hay 100001 columnas y la cabecera tiene 2.");
  }

  @Test
  void lineBreaksInsideQuotedCellsCountAsLines() throws Exception {
    Map<String, String> files = new LinkedHashMap<>(FILES);
    files.put("subjects.csv", "id;name\n\"MAT\";\"Mate\nmáticas\r\ny\rmás\"\nX;Y;Z\n");

    assertRejected(uploads(files), "subjects.csv, línea 6: hay 3 columnas y la cabecera tiene 2.");
  }

  @Test
  void aMultipartBodyThatCannotBeReadIsRejected() throws Exception {
    int before = problemCount();

    var response =
        send(
            request("/api/problems")
                .header("Content-Type", "multipart/form-data; boundary=x")
                .POST(BodyPublishers.ofString("--x\r\nnot a part")));

    ProblemApiTest.assertProblem(
        response, 400, "Petición no válida", "La petición no se puede procesar.");
    assertThat(problemCount()).isEqualTo(before);
  }

  private static List<Upload> uploads(Map<String, String> files) {
    List<Upload> uploads = new ArrayList<>();
    files.forEach(
        (name, text) -> uploads.add(new Upload(name, text.getBytes(StandardCharsets.UTF_8))));
    return uploads;
  }

  private HttpResponse<String> upload(String name, List<Upload> files)
      throws IOException, InterruptedException {
    return send(uploadRequest(name, files));
  }

  private HttpRequest.Builder uploadRequest(String name, List<Upload> files) throws IOException {
    return request("/api/problems")
        .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
        .POST(BodyPublishers.ofByteArray(multipartBody(name, files)));
  }

  private static final String BOUNDARY = "csv-boundary";

  private static byte[] multipartBody(String name, List<Upload> files) throws IOException {
    String boundary = BOUNDARY;
    var body = new ByteArrayOutputStream();
    if (name != null) {
      part(body, boundary, "name=\"name\"", name.getBytes(StandardCharsets.UTF_8));
    }
    for (Upload file : files) {
      part(
          body,
          boundary,
          "name=\"files\"; filename=\"" + file.filename + "\"\r\nContent-Type: text/csv",
          file.content);
    }
    body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
    return body.toByteArray();
  }

  private static void part(
      ByteArrayOutputStream body, String boundary, String disposition, byte[] content)
      throws IOException {
    body.write(
        ("--" + boundary + "\r\nContent-Disposition: form-data; " + disposition + "\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8));
    body.write(content);
    body.write("\r\n".getBytes(StandardCharsets.UTF_8));
  }

  private void assertRejected(List<Upload> files, String detail)
      throws IOException, InterruptedException {
    int before = problemCount();

    var response = upload("IES", files);

    ProblemApiTest.assertProblem(response, 400, "Documento no válido", detail);
    assertThat(tree(response).get("detail").asString()).isEqualTo(detail);
    assertThat(problemCount()).isEqualTo(before);
  }

  private JsonNode document(String id) throws IOException, InterruptedException {
    return tree(get("/api/problems/" + id)).get("document");
  }

  private JsonNode documentOfJsonImport(String json) throws IOException, InterruptedException {
    var created = post("/api/problems", json);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return document(tree(created).get("id").asString());
  }
}
