package com.schooltimetable.engine.instances;

import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.StudentGroup;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Writes a synthetic instance in the import format (S2), with Spanish names. By hand, as the engine
 * must not depend on Jackson even in tests. Pins are not written: the instances have none.
 */
final class SampleExporter {

  private static final List<String> TEACHER_NAMES =
      List.of(
          "Ana García",
          "Luis Martínez",
          "Carmen López",
          "Javier Sánchez",
          "María Pérez",
          "Antonio Gómez",
          "Laura Fernández",
          "Manuel Ruiz",
          "Elena Díaz",
          "Pablo Moreno");

  private static final Map<String, String> ROOM_NAMES =
      Map.of(
          "lab-1", "Laboratorio 1",
          "lab-2", "Laboratorio 2",
          "gym", "Gimnasio",
          "computers", "Aula de informática");

  static String json(String name, Problem problem) {
    List<String> teacherIds = problem.teachers().stream().map(t -> t.id()).toList();
    return document(
            field("name", string(name)),
            field(
                "grid",
                object(
                    field("days", array(problem.timeGrid().days(), SampleExporter::string)),
                    field(
                        "periods",
                        array(
                            problem.timeGrid().periods(),
                            p ->
                                object(
                                    field("label", string(p.label())),
                                    field("breakAfter", String.valueOf(p.breakAfter()))))))),
            field(
                "teachers",
                lines(
                    problem.teachers(),
                    t ->
                        object(
                            field("id", string(t.id())),
                            field("name", string(TEACHER_NAMES.get(teacherIds.indexOf(t.id())))),
                            field("unavailable", slots(t.unavailable())),
                            field("undesired", slots(t.undesired()))))),
            field("studentSets", lines(problem.studentSets(), SampleExporter::studentSet)),
            field(
                "rooms",
                lines(
                    problem.rooms(),
                    r ->
                        object(
                            field("id", string(r.id())),
                            field("name", string(ROOM_NAMES.get(r.id()))),
                            field("capacity", String.valueOf(r.capacity())),
                            field("type", string(r.type()))))),
            field(
                "subjects",
                lines(
                    problem.subjects(),
                    s -> object(field("id", string(s.id())), field("name", string(s.name()))))),
            field("lessons", lines(problem.lessons(), SampleExporter::lesson)),
            field(
                "blocks",
                lines(
                    problem.blocks(),
                    b ->
                        object(
                            field("id", string(b.id())),
                            field("lessonIds", array(b.lessonIds(), SampleExporter::string))))),
            field(
                "weights",
                object(
                    field("gaps", String.valueOf(problem.weights().gaps())),
                    field("spread", String.valueOf(problem.weights().spread())),
                    field("undesiredSlots", String.valueOf(problem.weights().undesiredSlots())),
                    field("changes", String.valueOf(problem.weights().changes())))))
        + "\n";
  }

  /** "1A" is "1º ESO A"; its subgroups "1A-opt1" and "1A-labA" hang from "1º A". */
  private static String studentSet(StudentGroup set) {
    String group = set.parentId().orElse(set.id());
    String level = group.substring(0, group.length() - 1) + "º";
    String letter = group.substring(group.length() - 1);
    String suffix = set.id().substring(group.length());
    String name =
        set.isClassGroup()
            ? level + " ESO " + letter
            : level
                + " "
                + letter
                + (suffix.startsWith("-opt")
                    ? " Optativa " + suffix.substring("-opt".length())
                    : " Prácticas " + suffix.substring("-lab".length()));
    return object(
        field("id", string(set.id())),
        field("name", string(name)),
        field("size", String.valueOf(set.size())),
        set.parentId().map(id -> field("parentId", string(id))).orElse(null),
        set.division().map(d -> field("division", string(d))).orElse(null));
  }

  private static String lesson(Lesson lesson) {
    return object(
        field("id", string(lesson.id())),
        field("subjectId", string(lesson.subjectId())),
        field("teacherIds", array(lesson.teacherIds(), SampleExporter::string)),
        field("studentSetIds", array(lesson.studentSetIds(), SampleExporter::string)),
        field("sessionLengths", array(lesson.sessionLengths(), String::valueOf)),
        lesson.roomType().map(type -> field("roomType", string(type))).orElse(null));
  }

  /** Sorted, as the iteration order of the model's sets changes from one run to the next. */
  private static String slots(Set<Slot> slots) {
    return array(
        slots.stream().sorted().toList(),
        s ->
            object(
                field("day", String.valueOf(s.day())),
                field("period", String.valueOf(s.period()))));
  }

  private static String string(String value) {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }

  private static String field(String name, String value) {
    return string(name) + ": " + value;
  }

  private static String object(String... fields) {
    return "{" + join(", ", fields) + "}";
  }

  /** The top-level object, one field per line. */
  private static String document(String... fields) {
    return "{\n  " + join(",\n  ", fields) + "\n}";
  }

  private static String join(String separator, String... fields) {
    return java.util.Arrays.stream(fields)
        .filter(f -> f != null)
        .collect(Collectors.joining(separator));
  }

  private static <T> String array(List<T> items, Function<T, String> write) {
    return items.stream().map(write).collect(Collectors.joining(", ", "[", "]"));
  }

  /** An array with one item per line. */
  private static <T> String lines(List<T> items, Function<T, String> write) {
    return IntStream.range(0, items.size())
        .mapToObj(i -> "\n    " + write.apply(items.get(i)))
        .collect(Collectors.joining(",", "[", "\n  ]"));
  }

  private SampleExporter() {}
}
