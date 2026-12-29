package com.schooltimetable.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Subject;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * The import format, which is also the stored format. The absent optional lists and weights are
 * filled in, so a stored document always carries them.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
record ProblemDocument(
    String name,
    Grid grid,
    List<TeacherDoc> teachers,
    List<StudentSetDoc> studentSets,
    List<RoomDoc> rooms,
    List<SubjectDoc> subjects,
    List<LessonDoc> lessons,
    List<BlockDoc> blocks,
    List<PinDoc> pins,
    Weights weights) {

  ProblemDocument {
    blocks = blocks == null ? List.of() : blocks;
    pins = pins == null ? List.of() : pins;
    weights = weights == null ? new Weights(1, 1, 1, 1) : weights;
  }

  record Grid(List<String> days, List<PeriodDoc> periods) {}

  record PeriodDoc(String label, Boolean breakAfter) {}

  record SlotDoc(Integer day, Integer period) {
    Slot toSlot(String path) {
      return new Slot(required(day, path + ".day"), required(period, path + ".period"));
    }
  }

  record TeacherDoc(String id, String name, List<SlotDoc> unavailable, List<SlotDoc> undesired) {
    TeacherDoc {
      unavailable = unavailable == null ? List.of() : unavailable;
      undesired = undesired == null ? List.of() : undesired;
    }
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record StudentSetDoc(String id, String name, Integer size, String parentId, String division) {}

  record RoomDoc(String id, String name, Integer capacity, String type) {}

  record SubjectDoc(String id, String name) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record LessonDoc(
      String id,
      String subjectId,
      List<String> teacherIds,
      List<String> studentSetIds,
      List<Integer> sessionLengths,
      String roomType) {}

  record BlockDoc(String id, List<String> lessonIds) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record PinDoc(String lessonId, Integer index, Integer day, Integer period, String roomId) {}

  record Weights(Integer gaps, Integer spread, Integer undesiredSlots, Integer changes) {}

  ProblemDocument withPins(List<PinDoc> pins) {
    return new ProblemDocument(
        name, grid, teachers, studentSets, rooms, subjects, lessons, blocks, pins, weights);
  }

  /** The engine model of this document, without a Reference timetable. */
  Problem toProblem() {
    return toProblem(Optional.empty());
  }

  /**
   * The engine model of this document.
   *
   * @throws IllegalArgumentException when a field is missing or the engine rejects the Problem
   */
  Problem toProblem(Optional<Timetable> reference) {
    required(name, "name");
    required(grid, "grid");
    return new Problem(
        new TimeGrid(
            list(grid.days(), "grid.days", (day, path) -> day),
            list(
                grid.periods(),
                "grid.periods",
                (p, path) ->
                    new Period(
                        required(p.label(), path + ".label"),
                        required(p.breakAfter(), path + ".breakAfter")))),
        list(
            teachers,
            "teachers",
            (t, path) ->
                new Teacher(
                    required(t.id(), path + ".id"),
                    required(t.name(), path + ".name"),
                    slots(t.unavailable(), path + ".unavailable"),
                    slots(t.undesired(), path + ".undesired"))),
        list(
            studentSets,
            "studentSets",
            (s, path) ->
                new StudentGroup(
                    required(s.id(), path + ".id"),
                    required(s.name(), path + ".name"),
                    required(s.size(), path + ".size"),
                    Optional.ofNullable(s.parentId()),
                    Optional.ofNullable(s.division()))),
        list(
            rooms,
            "rooms",
            (r, path) ->
                new Room(
                    required(r.id(), path + ".id"),
                    required(r.name(), path + ".name"),
                    required(r.capacity(), path + ".capacity"),
                    required(r.type(), path + ".type"))),
        list(
            subjects,
            "subjects",
            (s, path) ->
                new Subject(required(s.id(), path + ".id"), required(s.name(), path + ".name"))),
        list(
            lessons,
            "lessons",
            (l, path) ->
                new Lesson(
                    required(l.id(), path + ".id"),
                    required(l.subjectId(), path + ".subjectId"),
                    strings(l.teacherIds(), path + ".teacherIds"),
                    strings(l.studentSetIds(), path + ".studentSetIds"),
                    list(l.sessionLengths(), path + ".sessionLengths", (n, p) -> n),
                    Optional.ofNullable(l.roomType()))),
        list(
            blocks,
            "blocks",
            (b, path) ->
                new SimultaneousBlock(
                    required(b.id(), path + ".id"), strings(b.lessonIds(), path + ".lessonIds"))),
        list(
            pins,
            "pins",
            (p, path) ->
                new Pin(
                    new SessionId(
                        required(p.lessonId(), path + ".lessonId"),
                        required(p.index(), path + ".index")),
                    new SlotDoc(p.day(), p.period()).toSlot(path),
                    Optional.ofNullable(p.roomId()))),
        new SoftWeights(
            required(weights.gaps(), "weights.gaps"),
            required(weights.spread(), "weights.spread"),
            required(weights.undesiredSlots(), "weights.undesiredSlots"),
            required(weights.changes(), "weights.changes")),
        reference);
  }

  private static Set<Slot> slots(List<SlotDoc> docs, String path) {
    return new HashSet<>(list(docs, path, SlotDoc::toSlot));
  }

  private static List<String> strings(List<String> values, String path) {
    return list(values, path, (value, p) -> value);
  }

  private static <T, R> List<R> list(List<T> docs, String path, BiFunction<T, String, R> map) {
    required(docs, path);
    List<R> result = new ArrayList<>(docs.size());
    for (int i = 0; i < docs.size(); i++) {
      String element = path + "[" + i + "]";
      result.add(map.apply(required(docs.get(i), element), element));
    }
    return result;
  }

  private static <T> T required(T value, String path) {
    if (value == null) {
      throw new IllegalArgumentException("falta el campo obligatorio " + path);
    }
    return value;
  }
}
