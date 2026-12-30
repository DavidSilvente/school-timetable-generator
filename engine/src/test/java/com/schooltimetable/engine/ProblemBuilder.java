package com.schooltimetable.engine;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Subject;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.IntStream;

/** Concise construction of Problems for tests. */
public final class ProblemBuilder {

  private TimeGrid grid = defaultGrid();
  private final List<Teacher> teachers = new ArrayList<>();
  private final List<StudentGroup> studentSets = new ArrayList<>();
  private final List<Room> rooms = new ArrayList<>();
  private final List<Subject> subjects = new ArrayList<>();
  private final List<Lesson> lessons = new ArrayList<>();
  private final List<SimultaneousBlock> blocks = new ArrayList<>();
  private final List<Pin> pins = new ArrayList<>();
  private SoftWeights weights = SoftWeights.NONE;
  private Optional<Timetable> reference = Optional.empty();
  private final List<SpreadRule> spreadRules = new ArrayList<>();
  private boolean autoSubjects = true;

  public static ProblemBuilder problem() {
    return new ProblemBuilder();
  }

  /** 5 days of 6 periods, with a Break after the 3rd period. */
  public static TimeGrid defaultGrid() {
    return new TimeGrid(
        List.of("Mon", "Tue", "Wed", "Thu", "Fri"),
        IntStream.rangeClosed(1, 6).mapToObj(p -> new Period("P" + p, p == 3)).toList());
  }

  public static Assignment at(String lessonId, int index, int day, int period) {
    return new Assignment(new SessionId(lessonId, index), new Slot(day, period), Optional.empty());
  }

  public static Assignment at(String lessonId, int index, int day, int period, String roomId) {
    return new Assignment(
        new SessionId(lessonId, index), new Slot(day, period), Optional.of(roomId));
  }

  /** An Assignment with one Room per role. */
  public static Assignment atRooms(
      String lessonId, int index, int day, int period, String... roomIds) {
    return new Assignment(new SessionId(lessonId, index), new Slot(day, period), List.of(roomIds));
  }

  /** A Pin fixing Rooms by role; a null leaves its role free. */
  public ProblemBuilder pinRooms(
      String lessonId, int index, int day, int period, String... roomIds) {
    pins.add(
        new Pin(
            new SessionId(lessonId, index),
            new Slot(day, period),
            Arrays.stream(roomIds).map(Optional::ofNullable).toList()));
    return this;
  }

  public ProblemBuilder grid(TimeGrid value) {
    grid = value;
    return this;
  }

  public ProblemBuilder teacher(String id) {
    return teacher(Teacher.of(id));
  }

  public ProblemBuilder teacher(Teacher teacher) {
    teachers.add(teacher);
    return this;
  }

  public ProblemBuilder classGroup(String id, int size) {
    return studentSet(StudentGroup.classGroup(id, size));
  }

  public ProblemBuilder subgroup(String id, int size, String parentId, String division) {
    return studentSet(StudentGroup.subgroup(id, size, parentId, division));
  }

  public ProblemBuilder studentSet(StudentGroup studentSet) {
    studentSets.add(studentSet);
    return this;
  }

  public ProblemBuilder room(String id, int capacity, String type) {
    rooms.add(Room.of(id, capacity, type));
    return this;
  }

  public ProblemBuilder subject(String id) {
    subjects.add(new Subject(id, id));
    return this;
  }

  /** Stops {@link #build()} from declaring the Subjects that Lessons name. */
  public ProblemBuilder withoutAutoSubjects() {
    autoSubjects = false;
    return this;
  }

  public ProblemBuilder lesson(
      String id, String teacherId, String studentSetId, Integer... lengths) {
    return lesson(id, List.of(teacherId), List.of(studentSetId), List.of(lengths));
  }

  public ProblemBuilder lesson(
      String id, List<String> teacherIds, List<String> studentSetIds, List<Integer> lengths) {
    return lesson(
        new Lesson(id, "subject-" + id, teacherIds, studentSetIds, lengths, Optional.empty()));
  }

  public ProblemBuilder lesson(
      String id,
      List<String> teacherIds,
      List<String> studentSetIds,
      List<Integer> lengths,
      String roomType) {
    return lesson(
        new Lesson(id, "subject-" + id, teacherIds, studentSetIds, lengths, Optional.of(roomType)));
  }

  public ProblemBuilder lesson(
      String id,
      List<String> teacherIds,
      List<String> studentSetIds,
      List<Integer> lengths,
      List<String> roomTypes) {
    return lesson(new Lesson(id, "subject-" + id, teacherIds, studentSetIds, lengths, roomTypes));
  }

  public ProblemBuilder lesson(Lesson lesson) {
    lessons.add(lesson);
    return this;
  }

  public ProblemBuilder block(String id, String... lessonIds) {
    blocks.add(new SimultaneousBlock(id, List.of(lessonIds)));
    return this;
  }

  public ProblemBuilder pin(String lessonId, int index, int day, int period) {
    pins.add(new Pin(new SessionId(lessonId, index), new Slot(day, period), Optional.empty()));
    return this;
  }

  public ProblemBuilder pin(String lessonId, int index, int day, int period, String roomId) {
    pins.add(new Pin(new SessionId(lessonId, index), new Slot(day, period), Optional.of(roomId)));
    return this;
  }

  public ProblemBuilder weights(int gaps, int spread, int undesiredSlots, int changes) {
    weights = new SoftWeights(gaps, spread, undesiredSlots, changes);
    return this;
  }

  public ProblemBuilder reference(Assignment... assignments) {
    reference = Optional.of(new Timetable(List.of(assignments)));
    return this;
  }

  /** A hard spread rule; each limit is made with {@link #limit}. */
  public ProblemBuilder hardSpread(String id, List<String> lessonIds, SpreadRule.Limit... limits) {
    spreadRules.add(new SpreadRule(id, lessonIds, List.of(limits), OptionalInt.empty()));
    return this;
  }

  public ProblemBuilder softSpread(
      String id, int weight, List<String> lessonIds, SpreadRule.Limit... limits) {
    spreadRules.add(new SpreadRule(id, lessonIds, List.of(limits), OptionalInt.of(weight)));
    return this;
  }

  public static SpreadRule.Limit limit(int minimum, int maximum, Integer... days) {
    return new SpreadRule.Limit(Set.of(days), minimum, maximum);
  }

  public Problem build() {
    List<Subject> declared = new ArrayList<>(subjects);
    if (autoSubjects) {
      lessons.stream()
          .map(Lesson::subjectId)
          .distinct()
          .filter(id -> subjects.stream().noneMatch(s -> s.id().equals(id)))
          .forEach(id -> declared.add(new Subject(id, id)));
    }
    return new Problem(
        grid,
        teachers,
        studentSets,
        rooms,
        declared,
        lessons,
        blocks,
        pins,
        weights,
        reference,
        spreadRules);
  }
}
