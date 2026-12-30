package com.schooltimetable.web;

import com.schooltimetable.engine.model.InvalidProblemException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.function.Function;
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

  /** A line; only the first cells of a very wide one are kept, but all are counted. */
  private record CsvRecord(int line, List<String> cells, int count, boolean blank) {}

  /** More than any table has columns, so a header that fits has all its cells. */
  private static final int KEPT_CELLS = 16;

  private record Row(String file, int line, List<String> header, List<String> cells) {

    /** The cell, or null when it is empty or its column is absent. */
    String get(String column) {
      int index = header.indexOf(column);
      return index < 0 || cells.get(index).isEmpty() ? null : cells.get(index);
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

  private record Location(String file, int line) {}

  private final Map<Table, MultipartFile> files = new EnumMap<>(Table.class);

  /** The row that defines each entity, keyed by the engine's kind and id, such as "Lesson L1". */
  private final Map<String, Location> defined = new HashMap<>();

  private final List<String> days = new ArrayList<>();
  private final Map<String, Integer> dayIndex = new HashMap<>();
  private final NavigableSet<Integer> dayNameLengths = new TreeSet<>();
  private final Map<String, Integer> periodIndex = new HashMap<>();
  private final List<ProblemDocument.PeriodDoc> periods = new ArrayList<>();

  private CsvImport() {}

  static ProblemDocument read(String name, List<MultipartFile> files) {
    CsvImport csv = new CsvImport();
    csv.accept(files);
    ProblemDocument document = csv.document(name);
    csv.validate(document);
    return document;
  }

  private void accept(List<MultipartFile> uploads) {
    for (MultipartFile file : uploads) {
      String filename = file.getOriginalFilename();
      Table table =
          Arrays.stream(Table.values())
              .filter(t -> t.file.equalsIgnoreCase(filename))
              .findFirst()
              .orElseThrow(() -> error(filename, "nombre de archivo desconocido."));
      if (files.put(table, file) != null) {
        throw error(table.file, "el archivo está repetido.");
      }
    }
    for (Table table : Table.values()) {
      if (table.mandatory && !files.containsKey(table)) {
        throw error(table.file, "falta este archivo obligatorio.");
      }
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

  /**
   * Checks and maps one row at a time, so an invalid file fails at its first error without the rest
   * of it being held in memory.
   */
  private <T> List<T> rows(Table table, Function<Row, T> map) {
    List<T> result = new ArrayList<>();
    MultipartFile file = files.get(table);
    if (file == null) {
      return result;
    }
    Records records = new Records(table.file, text(table, file));
    List<String> header = header(table, records.next());
    for (CsvRecord record = records.next(); record != null; record = records.next()) {
      if (record.count() != header.size()) {
        throw error(
            table.file,
            record.line(),
            "hay %d columnas y la cabecera tiene %d.".formatted(record.count(), header.size()));
      }
      Row row = new Row(table.file, record.line(), header, record.cells());
      for (String column : table.required) {
        if (row.get(column) == null) {
          throw row.fail("falta el valor de la columna «%s».".formatted(column));
        }
      }
      result.add(map.apply(row));
    }
    return result;
  }

  private static List<String> header(Table table, CsvRecord first) {
    List<String> header = first == null ? List.of() : first.cells();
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
    return header;
  }

  /**
   * The records of ';' separated text; a quoted cell may hold ';', line breaks and doubled quotes.
   * Blank lines, often left by spreadsheets as separators only, are skipped except the first one,
   * which is always the header.
   */
  private static final class Records {

    private final String file;
    private final String text;
    private int position;
    private int line = 1;

    Records(String file, String text) {
      this.file = file;
      this.text = text;
    }

    /** The next record, or null at the end of the text. */
    CsvRecord next() {
      while (position < text.length()) {
        CsvRecord record = read();
        if (record.line() == 1 || !record.blank()) {
          return record;
        }
      }
      return null;
    }

    private CsvRecord read() {
      int length = text.length();
      int start = line;
      List<String> cells = new ArrayList<>();
      int count = 0;
      boolean blank = true;
      while (true) {
        StringBuilder cell = new StringBuilder();
        if (position < length && text.charAt(position) == '"') {
          position++;
          while (true) {
            if (position == length) {
              throw error(file, start, "las comillas no están bien cerradas.");
            }
            char c = text.charAt(position++);
            if (c == '"') {
              if (position == length || text.charAt(position) != '"') {
                break;
              }
              position++;
            } else if (c == '\n'
                || (c == '\r' && (position == length || text.charAt(position) != '\n'))) {
              line++;
            }
            cell.append(c);
          }
          if (position < length && ";\r\n".indexOf(text.charAt(position)) < 0) {
            throw error(file, start, "las comillas no están bien cerradas.");
          }
        } else {
          while (position < length && ";\r\n".indexOf(text.charAt(position)) < 0) {
            cell.append(text.charAt(position++));
          }
        }
        blank &= cell.isEmpty();
        if (count++ < KEPT_CELLS) {
          cells.add(cell.toString());
        }
        if (position == length || text.charAt(position) != ';') {
          break;
        }
        position++;
      }
      if (position < length && text.charAt(position) == '\r') {
        position++;
      }
      if (position < length && text.charAt(position) == '\n') {
        position++;
      }
      line++;
      return new CsvRecord(start, cells, count, blank);
    }
  }

  private ProblemDocument document(String name) {
    readDays();
    readPeriods();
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

  private void readDays() {
    days.addAll(
        rows(
            Table.DAYS,
            row -> {
              String name = row.get("name");
              if (dayIndex.putIfAbsent(name, dayIndex.size()) != null) {
                throw row.fail("el día «%s» está repetido.".formatted(name));
              }
              dayNameLengths.add(name.length());
              return name;
            }));
  }

  private void readPeriods() {
    periods.addAll(
        rows(
            Table.PERIODS,
            row -> {
              String label = row.get("label");
              if (periodIndex.putIfAbsent(label, periodIndex.size()) != null) {
                throw row.fail("el periodo «%s» está repetido.".formatted(label));
              }
              String breakAfter = row.get("breakAfter");
              if (!breakAfter.equalsIgnoreCase("true") && !breakAfter.equalsIgnoreCase("false")) {
                throw row.fail(
                    "la columna «breakAfter» debe ser true o false, no «%s»."
                        .formatted(breakAfter));
              }
              return new ProblemDocument.PeriodDoc(label, Boolean.parseBoolean(breakAfter));
            }));
  }

  private List<ProblemDocument.TeacherDoc> teachers() {
    return rows(
        Table.TEACHERS,
        row -> {
          define("Teacher", row);
          return new ProblemDocument.TeacherDoc(
              row.get("id"),
              row.get("name"),
              row.list("unavailable").stream().map(slot -> slot(row, slot)).toList(),
              row.list("undesired").stream().map(slot -> slot(row, slot)).toList());
        });
  }

  private List<ProblemDocument.StudentSetDoc> studentSets() {
    List<ProblemDocument.StudentSetDoc> sets =
        rows(
            Table.STUDENT_SETS,
            row -> {
              define("Student set", row);
              return new ProblemDocument.StudentSetDoc(
                  row.get("id"),
                  row.get("name"),
                  row.integer("size", row.get("size")),
                  row.get("parentId"),
                  row.get("division"));
            });
    // A parent may be defined after its Subgroups.
    for (ProblemDocument.StudentSetDoc set : sets) {
      if (set.parentId() != null && !defined.containsKey("Student set " + set.parentId())) {
        Location location = defined.get("Student set " + set.id());
        throw error(
            location.file(),
            location.line(),
            "el grupo padre «%s» no existe.".formatted(set.parentId()));
      }
    }
    return sets;
  }

  private List<ProblemDocument.RoomDoc> rooms() {
    return rows(
        Table.ROOMS,
        row -> {
          define("Room", row);
          return new ProblemDocument.RoomDoc(
              row.get("id"),
              row.get("name"),
              row.integer("capacity", row.get("capacity")),
              row.get("type"));
        });
  }

  private List<ProblemDocument.SubjectDoc> subjects() {
    return rows(
        Table.SUBJECTS,
        row -> {
          define("Subject", row);
          return new ProblemDocument.SubjectDoc(row.get("id"), row.get("name"));
        });
  }

  private List<ProblemDocument.LessonDoc> lessons() {
    return rows(
        Table.LESSONS,
        row -> {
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
        });
  }

  private List<ProblemDocument.BlockDoc> blocks() {
    return rows(
        Table.BLOCKS,
        row -> {
          define("Block", row);
          for (String lesson : row.list("lessonIds")) {
            reference(row, "Lesson", lesson, "la carga «%s» no existe.");
          }
          return new ProblemDocument.BlockDoc(row.get("id"), row.list("lessonIds"));
        });
  }

  private void define(String kind, Row row) {
    if (defined.put(kind + " " + row.get("id"), new Location(row.file(), row.line())) != null) {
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
    ProblemDocument.SlotDoc found = null;
    int lastDay = -1;
    String unknownPeriod = null;
    // Looks up only the prefixes as long as some day name, not every day.
    for (int length : dayNameLengths) {
      if (length >= text.length()) {
        break;
      }
      if (text.charAt(length) != ' ') {
        continue;
      }
      Integer day = dayIndex.get(text.substring(0, length));
      if (day == null) {
        continue;
      }
      String label = text.substring(length + 1);
      Integer period = periodIndex.get(label);
      // Names with spaces can read two ways: the earliest day wins.
      if (period != null && (found == null || day < found.day())) {
        found = new ProblemDocument.SlotDoc(day, period);
      } else if (period == null && day > lastDay) {
        lastDay = day;
        unknownPeriod = label;
      }
    }
    if (found != null) {
      return found;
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
      throw ApiErrors.invalidProblem(where(e), e);
    }
  }

  private String where(IllegalArgumentException error) {
    if (!(error instanceof InvalidProblemException rejected)) {
      return "";
    }
    Location location =
        defined.get(rejected.params().get("kind") + " " + rejected.params().get("id"));
    return location == null ? "" : location.file() + ", línea " + location.line() + ": ";
  }

  private static RuntimeException error(String file, String message) {
    return ApiErrors.invalidDocument(file + ": " + message);
  }

  private static RuntimeException error(String file, int line, String message) {
    return ApiErrors.invalidDocument(file + ", línea " + line + ": " + message);
  }
}
