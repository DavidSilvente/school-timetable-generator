package com.schooltimetable.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.web.multipart.MultipartFile;

/** A Problem as one CSV file per entity, with errors naming the file and line. */
final class CsvImport {

  private enum Table {
    DAYS("days.csv", true, "name", ""),
    PERIODS("periods.csv", true, "label;breakAfter", ""),
    TEACHERS("teachers.csv", true, "id;name", "unavailable;undesired"),
    STUDENT_SETS("studentSets.csv", true, "id;name;size", "parentId;division"),
    ROOMS("rooms.csv", false, "id;name;capacity;type", ""),
    SUBJECTS("subjects.csv", true, "id;name", ""),
    LESSONS(
        "lessons.csv", true, "id;subjectId;teacherIds;studentSetIds;sessionLengths", "roomType"),
    BLOCKS("blocks.csv", false, "id;lessonIds", "");

    private final String file;
    private final boolean mandatory;

    @SuppressWarnings("ImmutableEnumChecker") // Set once from constants and never changed.
    private final List<String> required;

    @SuppressWarnings("ImmutableEnumChecker")
    private final List<String> columns;

    Table(String file, boolean mandatory, String required, String optional) {
      this.file = file;
      this.mandatory = mandatory;
      this.required = Arrays.asList(required.split(";", -1));
      this.columns = Arrays.asList((required + ";" + optional).split(";", -1));
    }
  }

  private record CsvRecord(int line, List<String> cells) {}

  private record Row(String file, int line, Map<String, String> cells) {

    /** The cell, or null when it is empty or its column is absent. */
    String get(String column) {
      String value = cells.getOrDefault(column, "");
      return value.isEmpty() ? null : value;
    }

    List<String> list(String column) {
      String value = get(column);
      return value == null ? List.of() : Arrays.asList(value.split("\\|", -1));
    }

    int integer(String column, String value) {
      try {
        return Integer.parseInt(value);
      } catch (NumberFormatException e) {
        throw fail("la columna «%s» debe ser un número entero, no «%s».".formatted(column, value));
      }
    }

    RuntimeException fail(String message) {
      return error(file, line, message);
    }
  }

  private final Map<Table, List<Row>> tables = new EnumMap<>(Table.class);

  /** The row that defines each entity, keyed as the engine names it, such as "Lesson L1". */
  private final Map<String, Row> defined = new HashMap<>();

  private final List<String> days = new ArrayList<>();
  private final List<ProblemDocument.PeriodDoc> periods = new ArrayList<>();

  private CsvImport() {}

  static ProblemDocument read(String name, List<MultipartFile> files) {
    CsvImport csv = new CsvImport();
    csv.readTables(files);
    ProblemDocument document = csv.document(name);
    csv.validate(document);
    return document;
  }

  private void readTables(List<MultipartFile> files) {
    Map<Table, MultipartFile> byTable = new EnumMap<>(Table.class);
    for (MultipartFile file : files) {
      String filename = file.getOriginalFilename();
      Table table =
          Arrays.stream(Table.values())
              .filter(t -> t.file.equalsIgnoreCase(filename))
              .findFirst()
              .orElseThrow(() -> error(filename, "nombre de archivo desconocido."));
      if (byTable.put(table, file) != null) {
        throw error(table.file, "el archivo está repetido.");
      }
    }
    for (Table table : Table.values()) {
      if (table.mandatory && !byTable.containsKey(table)) {
        throw error(table.file, "falta este archivo obligatorio.");
      }
    }
    for (Table table : Table.values()) {
      MultipartFile file = byTable.get(table);
      tables.put(table, file == null ? List.of() : rows(table, text(table, file)));
    }
  }

  private static String text(Table table, MultipartFile file) {
    try {
      return JsonBodies.utf8(file.getBytes());
    } catch (CharacterCodingException e) {
      throw ApiErrors.invalidDocument(table.file + ": el archivo no está codificado en UTF-8.", e);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static List<Row> rows(Table table, String text) {
    List<CsvRecord> records = records(table.file, text);
    List<String> header = records.isEmpty() ? List.of() : records.get(0).cells();
    for (int i = 0; i < header.size(); i++) {
      String column = header.get(i);
      if (!table.columns.contains(column) || column.isEmpty()) {
        throw error(table.file, 1, "columna desconocida «%s».".formatted(column));
      }
      if (header.indexOf(column) != i) {
        throw error(table.file, 1, "la columna «%s» está repetida.".formatted(column));
      }
    }
    for (String column : table.required) {
      if (!header.contains(column)) {
        throw error(table.file, 1, "falta la columna «%s».".formatted(column));
      }
    }

    List<Row> rows = new ArrayList<>();
    for (CsvRecord record : records.subList(Math.min(1, records.size()), records.size())) {
      List<String> cells = record.cells();
      if (cells.size() != header.size()) {
        throw error(
            table.file,
            record.line(),
            "hay %d columnas y la cabecera tiene %d.".formatted(cells.size(), header.size()));
      }
      Map<String, String> byColumn = new LinkedHashMap<>();
      for (int i = 0; i < header.size(); i++) {
        byColumn.put(header.get(i), cells.get(i));
      }
      Row row = new Row(table.file, record.line(), byColumn);
      for (String column : table.required) {
        if (row.get(column) == null) {
          throw row.fail("falta el valor de la columna «%s».".formatted(column));
        }
      }
      rows.add(row);
    }
    return rows;
  }

  /** Splits ';' separated text; a quoted cell may hold ';', line breaks and doubled quotes. */
  private static List<CsvRecord> records(String file, String text) {
    List<CsvRecord> records = new ArrayList<>();
    int length = text.length();
    int line = 1;
    int i = 0;
    while (i < length) {
      int start = line;
      List<String> cells = new ArrayList<>();
      while (true) {
        StringBuilder cell = new StringBuilder();
        if (i < length && text.charAt(i) == '"') {
          i++;
          while (true) {
            if (i == length) {
              throw error(file, start, "las comillas no están bien cerradas.");
            }
            char c = text.charAt(i++);
            if (c == '"') {
              if (i == length || text.charAt(i) != '"') {
                break;
              }
              i++;
            } else if (c == '\n' || (c == '\r' && (i == length || text.charAt(i) != '\n'))) {
              line++;
            }
            cell.append(c);
          }
          if (i < length && ";\r\n".indexOf(text.charAt(i)) < 0) {
            throw error(file, start, "las comillas no están bien cerradas.");
          }
        } else {
          while (i < length && ";\r\n".indexOf(text.charAt(i)) < 0) {
            cell.append(text.charAt(i++));
          }
        }
        cells.add(cell.toString());
        if (i == length || text.charAt(i) != ';') {
          break;
        }
        i++;
      }
      if (i < length && text.charAt(i) == '\r') {
        i++;
      }
      if (i < length && text.charAt(i) == '\n') {
        i++;
      }
      line++;
      // Blank rows, often left by spreadsheets as separators only, are not kept: a file full of
      // them would exhaust the memory. The first line is always the header.
      if (start == 1 || !cells.stream().allMatch(String::isEmpty)) {
        records.add(new CsvRecord(start, cells));
      }
    }
    return records;
  }

  private ProblemDocument document(String name) {
    readGrid();
    return new ProblemDocument(
        name,
        new ProblemDocument.Grid(days, periods),
        teachers(),
        studentSets(),
        rooms(),
        subjects(),
        lessons(),
        blocks(),
        null,
        null);
  }

  private void readGrid() {
    Set<String> names = new HashSet<>();
    for (Row row : tables.get(Table.DAYS)) {
      if (!names.add(row.get("name"))) {
        throw row.fail("el día «%s» está repetido.".formatted(row.get("name")));
      }
      days.add(row.get("name"));
    }
    Set<String> labels = new HashSet<>();
    for (Row row : tables.get(Table.PERIODS)) {
      String label = row.get("label");
      if (!labels.add(label)) {
        throw row.fail("el periodo «%s» está repetido.".formatted(label));
      }
      String breakAfter = row.get("breakAfter");
      if (!breakAfter.equalsIgnoreCase("true") && !breakAfter.equalsIgnoreCase("false")) {
        throw row.fail(
            "la columna «breakAfter» debe ser true o false, no «%s».".formatted(breakAfter));
      }
      periods.add(new ProblemDocument.PeriodDoc(label, Boolean.parseBoolean(breakAfter)));
    }
  }

  private List<ProblemDocument.TeacherDoc> teachers() {
    return tables.get(Table.TEACHERS).stream()
        .map(row -> {
          define("Teacher", row);
          return new ProblemDocument.TeacherDoc(
              row.get("id"),
              row.get("name"),
              row.list("unavailable").stream().map(slot -> slot(row, slot)).toList(),
              row.list("undesired").stream().map(slot -> slot(row, slot)).toList());
        })
        .toList();
  }

  private List<ProblemDocument.StudentSetDoc> studentSets() {
    List<ProblemDocument.StudentSetDoc> sets =
        tables.get(Table.STUDENT_SETS).stream()
            .map(row -> {
              define("Student set", row);
              return new ProblemDocument.StudentSetDoc(
                  row.get("id"),
                  row.get("name"),
                  row.integer("size", row.get("size")),
                  row.get("parentId"),
                  row.get("division"));
            })
            .toList();
    // A parent may be defined after its Subgroups.
    for (Row row : tables.get(Table.STUDENT_SETS)) {
      String parent = row.get("parentId");
      if (parent != null) {
        reference(row, "Student set", parent, "el grupo padre «%s» no existe.");
      }
    }
    return sets;
  }

  private List<ProblemDocument.RoomDoc> rooms() {
    return tables.get(Table.ROOMS).stream()
        .map(row -> {
          define("Room", row);
          return new ProblemDocument.RoomDoc(
              row.get("id"),
              row.get("name"),
              row.integer("capacity", row.get("capacity")),
              row.get("type"));
        })
        .toList();
  }

  private List<ProblemDocument.SubjectDoc> subjects() {
    return tables.get(Table.SUBJECTS).stream()
        .map(row -> {
          define("Subject", row);
          return new ProblemDocument.SubjectDoc(row.get("id"), row.get("name"));
        })
        .toList();
  }

  private List<ProblemDocument.LessonDoc> lessons() {
    return tables.get(Table.LESSONS).stream()
        .map(row -> {
          define("Lesson", row);
          reference(row, "Subject", row.get("subjectId"), "la materia «%s» no existe.");
          for (String teacher : row.list("teacherIds")) {
            reference(row, "Teacher", teacher, "el profesor «%s» no existe.");
          }
          for (String set : row.list("studentSetIds")) {
            reference(row, "Student set", set, "el grupo «%s» no existe.");
          }
          return new ProblemDocument.LessonDoc(
              row.get("id"),
              row.get("subjectId"),
              row.list("teacherIds"),
              row.list("studentSetIds"),
              row.list("sessionLengths").stream()
                  .map(n -> row.integer("sessionLengths", n))
                  .toList(),
              row.get("roomType"));
        })
        .toList();
  }

  private List<ProblemDocument.BlockDoc> blocks() {
    return tables.get(Table.BLOCKS).stream()
        .map(row -> {
          define("Block", row);
          for (String lesson : row.list("lessonIds")) {
            reference(row, "Lesson", lesson, "la carga «%s» no existe.");
          }
          return new ProblemDocument.BlockDoc(row.get("id"), row.list("lessonIds"));
        })
        .toList();
  }

  private void define(String kind, Row row) {
    if (defined.put(kind + " " + row.get("id"), row) != null) {
      throw row.fail("el identificador «%s» está repetido.".formatted(row.get("id")));
    }
  }

  private void reference(Row row, String kind, String id, String message) {
    if (!defined.containsKey(kind + " " + id)) {
      throw row.fail(message.formatted(id));
    }
  }

  /** A slot written as "{day name} {period label}", such as "Lunes 1.ª". */
  private ProblemDocument.SlotDoc slot(Row row, String text) {
    String unknownPeriod = null;
    for (int day = 0; day < days.size(); day++) {
      String prefix = days.get(day) + " ";
      if (!text.startsWith(prefix)) {
        continue;
      }
      String label = text.substring(prefix.length());
      for (int period = 0; period < periods.size(); period++) {
        if (periods.get(period).label().equals(label)) {
          return new ProblemDocument.SlotDoc(day, period);
        }
      }
      unknownPeriod = label;
    }
    if (unknownPeriod != null) {
      throw row.fail("el periodo «%s» no existe.".formatted(unknownPeriod));
    }
    int space = text.indexOf(' ');
    throw row.fail(
        space < 0
            ? "la franja «%s» no tiene la forma «día periodo».".formatted(text)
            : "el día «%s» no existe.".formatted(text.substring(0, space)));
  }

  /** Runs the engine's checks, placing its error at the row of the entity it names. */
  private void validate(ProblemDocument document) {
    try {
      document.toProblem();
    } catch (IllegalArgumentException e) {
      String message = e.getMessage();
      String detail =
          defined.entrySet().stream()
                  .filter(entry -> message.startsWith(entry.getKey() + ": "))
                  .findFirst()
                  .map(entry ->
                      entry.getValue().file() + ", línea " + entry.getValue().line() + ": ")
                  .orElse("")
              + message;
      throw ApiErrors.invalidDocument(detail, e);
    }
  }

  private static RuntimeException error(String file, String message) {
    return ApiErrors.invalidDocument(file + ": " + message);
  }

  private static RuntimeException error(String file, int line, String message) {
    return ApiErrors.invalidDocument(file + ", línea " + line + ": " + message);
  }
}
