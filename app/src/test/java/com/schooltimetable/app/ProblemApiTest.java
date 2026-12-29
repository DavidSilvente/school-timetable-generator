package com.schooltimetable.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

class ProblemApiTest extends ApiTest {

  @Test
  void importsAProblemAndReturnsItsDocument() throws Exception {
    HttpResponse<String> created = post("/api/problems", PROBLEM);

    assertThat(created.statusCode()).isEqualTo(201);
    String id = tree(created).get("id").asString();
    assertThat(tree(created).get("name").asString()).isEqualTo("IES Ejemplo");
    assertThat(created.headers().firstValue("Location")).hasValue("/api/problems/" + id);

    JsonNode problem = tree(get("/api/problems/" + id));
    assertThat(problem.get("id").asString()).isEqualTo(id);
    assertThat(problem.get("name").asString()).isEqualTo("IES Ejemplo");
    JsonNode document = problem.get("document");
    assertThat(document.at("/subjects/0/name").asString()).isEqualTo("Matemáticas");
    assertThat(document.at("/grid/periods/1/breakAfter").asBoolean()).isTrue();
    assertThat(document.at("/teachers/0/unavailable/0/period").asInt()).isEqualTo(2);
    assertThat(document.at("/lessons/0/roomType").asString()).isEqualTo("lab");
    assertThat(document.at("/lessons/1").has("roomType")).isFalse();
    assertThat(document.at("/studentSets/0").has("parentId")).isFalse();
    assertThat(document.get("blocks").size()).isZero();
    assertThat(document.get("pins").size()).isZero();
    assertThat(document.at("/teachers/0/undesired").size()).isZero();
    assertThat(document.at("/weights/gaps").asInt()).isEqualTo(1);
    assertThat(document.at("/weights/changes").asInt()).isEqualTo(1);
  }

  @Test
  void listsProblemsNewestFirst() throws Exception {
    String first = importProblem();
    String second = importProblem();

    JsonNode list = tree(get("/api/problems"));

    assertThat(list.get(0).get("id").asString()).isEqualTo(second);
    assertThat(list.get(1).get("id").asString()).isEqualTo(first);
    assertThat(list.get(0).get("name").asString()).isEqualTo("IES Ejemplo");
    assertThat(list.get(0).get("createdAt").asString()).endsWith("Z");
  }

  @ParameterizedTest
  @CsvSource({"/api/problems/00000000-0000-0000-0000-000000000000", "/api/problems/nada"})
  void unknownProblemIsNotFound(String path) throws Exception {
    assertProblem(get(path), 404, "No encontrado", "No existe");
  }

  @Test
  void malformedJsonNamesLineAndColumnAndStoresNothing() throws Exception {
    assertRejected("{\n  \"name\": \"Señor\" oops\n}", "línea 2, columna 19");
  }

  @Test
  void emptyBodyIsRejected() throws Exception {
    assertRejected("", "línea 1, columna 1");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "\"teacherIds\": [\"T1\"], \"studentSetIds\": [\"1A\"] | \"teacherIds\": [\"T9\"], \"studentSetIds\": [\"1A\"] | Lesson L1: unknown teacher T9",
        "\"capacity\": 30 | \"capacity\": 0 | Room LAB1: capacity must be positive",
        "\"size\": 25 | \"size\": \"muchos\" | línea 7",
        "\"size\": 25 | \"size\": 2.5 | línea 7",
        "\"size\": 25 | \"size\": 25, \"colour\": 1 | colour",
        "\"size\": 25 | \"parentId\": null | studentSets[0].size",
        "\"name\": \"IES Ejemplo\", | '' | name",
        "\"subjects\": [{\"id\": \"MAT\", \"name\": \"Matemáticas\"}] | \"subjects\": [null] | subjects[0]",
      })
  void invalidDocumentIsRejectedAndNotStored(String from, String to, String detail)
      throws Exception {
    assertThat(PROBLEM).contains(from);
    assertRejected(PROBLEM.replace(from, to), detail);
  }

  @Test
  void bodyThatIsNotUtf8IsRejected() throws Exception {
    int before = problemCount();
    HttpResponse<String> response =
        send(
            request("/api/problems")
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofByteArray(PROBLEM.getBytes(StandardCharsets.ISO_8859_1))));

    assertProblem(response, 400, "Documento no válido", "UTF-8");
    assertThat(problemCount()).isEqualTo(before);
  }

  @Test
  void otherContentTypeIsRejectedInSpanish() throws Exception {
    HttpResponse<String> response =
        send(
            request("/api/problems")
                .header("Content-Type", "text/plain")
                .POST(BodyPublishers.ofString(PROBLEM)));

    assertProblem(response, 415, "Tipo de contenido no admitido", "application/json");
  }

  @Test
  void aPinIsStoredInTheDocumentReplacedAndDeleted() throws Exception {
    String problem = "/api/problems/" + importProblem();
    String unpinned = get(problem).body();

    HttpResponse<String> pinned =
        put(problem + "/pins/L1/0", "{\"day\": 1, \"period\": 0, \"roomId\": \"LAB1\"}");
    put(problem + "/pins/L2/0", "{\"day\": 0, \"period\": 0, \"roomId\": null}");
    HttpResponse<String> replaced = put(problem + "/pins/L1/0", "{\"day\": 1, \"period\": 1}");

    assertThat(pinned.statusCode()).as(pinned.body()).isEqualTo(200);
    assertThat(tree(pinned))
        .isEqualTo(
            JSON.readTree(
                """
                {"pins": [{"lessonId": "L1", "index": 0, "day": 1, "period": 0, "roomId": "LAB1"}]}
                """));
    JsonNode pins =
        JSON.readTree(
            """
            [{"lessonId": "L2", "index": 0, "day": 0, "period": 0},
             {"lessonId": "L1", "index": 0, "day": 1, "period": 1}]
            """);
    assertThat(replaced.statusCode()).isEqualTo(200);
    assertThat(tree(replaced).get("pins")).isEqualTo(pins);
    assertThat(tree(get(problem)).at("/document/pins")).isEqualTo(pins);

    for (String session : new String[] {"L1/0", "L2/0", "L2/0"}) {
      HttpResponse<String> deleted = delete(problem + "/pins/" + session);
      assertThat(deleted.statusCode()).isEqualTo(204);
      assertThat(deleted.body()).isEmpty();
    }
    assertThat(get(problem).body()).isEqualTo(unpinned);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "L9/0 | {\"day\": 0, \"period\": 0} | Pin of session L9#0: unknown session",
        "L1/1 | {\"day\": 0, \"period\": 0} | Pin of session L1#1: unknown session",
        "L1/x | {\"day\": 0, \"period\": 0} | x",
        "L1/0 | {\"day\": 2, \"period\": 0} | is outside the grid",
        "L1/0 | {\"day\": 0, \"period\": 0, \"roomId\": \"NOPE\"} | unknown room NOPE",
        "L2/0 | {\"day\": 0, \"period\": 0, \"roomId\": \"LAB1\"} | on a lesson without Room type",
        "L1/0 | {\"period\": 0} | day",
        "L1/0 | {\"day\": 0} | period",
        "L1/0 | { | línea 1",
        "L1/0 | '' | línea 1",
      })
  void invalidPinIsRejectedAndNotStored(String session, String body, String detail)
      throws Exception {
    String problem = "/api/problems/" + importProblem();
    put(problem + "/pins/L1/0", "{\"day\": 1, \"period\": 0}");
    String before = get(problem).body();

    HttpResponse<String> response = put(problem + "/pins/" + session, body);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(tree(response).get("detail").asString()).contains(detail);
    assertThat(get(problem).body()).isEqualTo(before);
  }

  @Test
  void aCleanProblemHasNoFindings() throws Exception {
    HttpResponse<String> response = get("/api/problems/" + importProblem() + "/checks");

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(tree(response)).isEqualTo(JSON.readTree("{\"findings\": []}"));
  }

  @Test
  void aFailingCheckNamesItsEntitiesAndNumbers() throws Exception {
    String id = tree(post("/api/problems", OVERLOADED_TEACHER)).get("id").asString();

    HttpResponse<String> response = get("/api/problems/" + id + "/checks");

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(tree(response))
        .isEqualTo(JSON.readTree("{\"findings\": " + OVERLOAD_FINDINGS + "}"));
  }

  @Test
  void checksOfAnUnknownProblemAreNotFound() throws Exception {
    assertProblem(
        get("/api/problems/00000000-0000-0000-0000-000000000000/checks"),
        404,
        "No encontrado",
        "problema");
  }

  @Test
  void pinsOfAnUnknownProblemAreNotFound() throws Exception {
    String pin = "/api/problems/00000000-0000-0000-0000-000000000000/pins/L1/0";

    assertProblem(put(pin, "{\"day\": 0, \"period\": 0}"), 404, "No encontrado", "problema");
    assertProblem(delete(pin), 404, "No encontrado", "problema");
  }

  private void assertRejected(String body, String detail) throws IOException, InterruptedException {
    int before = problemCount();
    assertProblem(post("/api/problems", body), 400, "Documento no válido", detail);
    assertThat(problemCount()).isEqualTo(before);
  }

  static void assertProblem(
      HttpResponse<String> response, int status, String title, String detail) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(tree(response).get("title").asString()).isEqualTo(title);
    assertThat(tree(response).get("detail").asString()).contains(detail);
  }
}
