package com.schooltimetable.web;

import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.Session;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A Timetable as CSV for a Spanish Excel: one line per Session, ';' separated, UTF-8 with BOM. */
final class TimetableCsv {

  private TimetableCsv() {}

  static byte[] write(Problem problem, List<AssignmentDoc> assignments) {
    Comparator<AssignmentDoc> order =
        Comparator.comparingInt(AssignmentDoc::day)
            .thenComparingInt(AssignmentDoc::period)
            .thenComparing(a -> subject(problem, lesson(problem, a)))
            .thenComparing(AssignmentDoc::lessonId)
            .thenComparingInt(AssignmentDoc::index);
    String csv =
        Stream.concat(
                Stream.of("\uFEFFDía;Franja;Asignatura;Grupos;Profesores;Aula"),
                assignments.stream().sorted(order).map(a -> line(problem, a)))
            .collect(Collectors.joining("\r\n", "", "\r\n"));
    return csv.getBytes(StandardCharsets.UTF_8);
  }

  private static String line(Problem problem, AssignmentDoc assignment) {
    Lesson lesson = lesson(problem, assignment);
    Session session = problem.session(assignment.session()).orElseThrow();
    return Stream.of(
            problem.timeGrid().days().get(assignment.day()),
            periods(problem, assignment.period(), session.length()),
            subject(problem, lesson),
            lesson.studentSetIds().stream()
                .map(id -> problem.studentSet(id).orElseThrow().name())
                .collect(Collectors.joining(", ")),
            lesson.teacherIds().stream()
                .map(id -> problem.teacher(id).orElseThrow().name())
                .collect(Collectors.joining(", ")),
            // A move may name a Room the Problem does not have.
            problem.room(assignment.roomId()).map(Room::name).orElse(""))
        .map(TimetableCsv::field)
        .collect(Collectors.joining(";"));
  }

  private static String periods(Problem problem, int start, int length) {
    List<Period> periods = problem.timeGrid().periods();
    // A move may start a Double period in the last Period of the Day.
    int end = Math.min(start + length, periods.size()) - 1;
    String first = periods.get(start).label();
    return end == start ? first : first + " – " + periods.get(end).label();
  }

  private static Lesson lesson(Problem problem, AssignmentDoc assignment) {
    return problem.lesson(assignment.lessonId()).orElseThrow();
  }

  private static String subject(Problem problem, Lesson lesson) {
    return problem.subject(lesson.subjectId()).orElseThrow().name();
  }

  private static String field(String raw) {
    // A spreadsheet reads these leading characters as the start of a formula.
    String value = !raw.isEmpty() && "=+-@\t\r".indexOf(raw.charAt(0)) >= 0 ? "'" + raw : raw;
    return value.chars().anyMatch(c -> c == ';' || c == '"' || c == '\r' || c == '\n')
        ? "\"" + value.replace("\"", "\"\"") + "\""
        : value;
  }
}
