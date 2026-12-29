package com.schooltimetable.engine.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Everything the engine needs. A constructed Problem is consistent: an invalid one is rejected with
 * an {@link IllegalArgumentException} naming the offending id. The Reference timetable is not
 * validated, as it may name Sessions removed since.
 */
public final class Problem {

  private final TimeGrid timeGrid;
  private final List<Teacher> teachers;
  private final List<StudentGroup> studentSets;
  private final List<Room> rooms;
  private final List<Subject> subjects;
  private final List<Lesson> lessons;
  private final List<SimultaneousBlock> blocks;
  private final List<Pin> pins;
  private final SoftWeights weights;
  private final Optional<Timetable> reference;
  private final List<Session> sessions;

  private final Map<String, Teacher> teachersById;
  private final Map<String, StudentGroup> studentSetsById;
  private final Map<String, Room> roomsById;
  private final Map<String, Subject> subjectsById;
  private final Map<String, Lesson> lessonsById;
  private final Map<SessionId, Session> sessionsById = new HashMap<>();
  private final Map<String, SimultaneousBlock> blocksByLesson = new HashMap<>();
  private final Map<SessionId, Pin> pinsBySession = new HashMap<>();

  public Problem(
      TimeGrid timeGrid,
      List<Teacher> teachers,
      List<StudentGroup> studentSets,
      List<Room> rooms,
      List<Subject> subjects,
      List<Lesson> lessons,
      List<SimultaneousBlock> blocks,
      List<Pin> pins,
      SoftWeights weights,
      Optional<Timetable> reference) {
    this.timeGrid = Objects.requireNonNull(timeGrid, "timeGrid");
    this.teachers = List.copyOf(teachers);
    this.studentSets = List.copyOf(studentSets);
    this.rooms = List.copyOf(rooms);
    this.subjects = List.copyOf(subjects);
    this.lessons = List.copyOf(lessons);
    this.blocks = List.copyOf(blocks);
    this.pins = List.copyOf(pins);
    this.weights = Objects.requireNonNull(weights, "weights");
    this.reference = Objects.requireNonNull(reference, "reference");

    require(timeGrid.dayCount() > 0, "Time grid: days are empty");
    require(timeGrid.periodCount() > 0, "Time grid: periods are empty");
    teachersById = index("Teacher", this.teachers, Teacher::id);
    studentSetsById = index("Student set", this.studentSets, StudentGroup::id);
    roomsById = index("Room", this.rooms, Room::id);
    subjectsById = index("Subject", this.subjects, Subject::id);
    lessonsById = index("Lesson", this.lessons, Lesson::id);
    index("Block", this.blocks, SimultaneousBlock::id);

    this.teachers.forEach(this::checkTeacher);
    this.studentSets.forEach(this::checkStudentSet);
    this.rooms.forEach(this::checkRoom);
    this.lessons.forEach(this::checkLesson);
    this.sessions = this.lessons.stream().flatMap(l -> l.sessions().stream()).toList();
    this.sessions.forEach(s -> sessionsById.put(s.id(), s));
    this.blocks.forEach(this::checkBlock);
    this.pins.forEach(this::checkPin);
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalArgumentException(message);
    }
  }

  private static <T> Map<String, T> index(String kind, List<T> items, Function<T, String> id) {
    Map<String, T> byId = new LinkedHashMap<>();
    for (T item : items) {
      require(
          byId.put(id.apply(item), item) == null,
          "%s %s: duplicate id".formatted(kind, id.apply(item)));
    }
    return Collections.unmodifiableMap(byId);
  }

  private void checkTeacher(Teacher teacher) {
    for (Set<Slot> slots : List.of(teacher.unavailable(), teacher.undesired())) {
      for (Slot slot : slots) {
        require(
            timeGrid.contains(slot),
            "Teacher %s: slot %s is outside the grid".formatted(teacher.id(), slot));
      }
    }
  }

  private void checkStudentSet(StudentGroup set) {
    String prefix = "Student set " + set.id() + ": ";
    require(set.size() > 0, prefix + "size must be positive");
    if (set.isClassGroup()) {
      return;
    }
    String parentId = set.parentId().orElseThrow();
    StudentGroup parent = studentSetsById.get(parentId);
    require(parent != null, prefix + "unknown parent " + parentId);
    require(parent.isClassGroup(), prefix + "parent " + parentId + " is a Subgroup");
    require(!set.division().orElse("").isBlank(), prefix + "blank Division");
    require(set.size() <= parent.size(), prefix + "larger than its Class group " + parentId);
  }

  private void checkRoom(Room room) {
    require(room.capacity() > 0, "Room %s: capacity must be positive".formatted(room.id()));
    require(!room.type().isBlank(), "Room %s: blank type".formatted(room.id()));
  }

  private void checkLesson(Lesson lesson) {
    String prefix = "Lesson " + lesson.id() + ": ";
    require(
        subjectsById.containsKey(lesson.subjectId()),
        prefix + "unknown subject " + lesson.subjectId());

    require(!lesson.teacherIds().isEmpty(), prefix + "no teacher");
    Set<String> seen = new HashSet<>();
    for (String teacherId : lesson.teacherIds()) {
      require(teachersById.containsKey(teacherId), prefix + "unknown teacher " + teacherId);
      require(seen.add(teacherId), prefix + "repeated teacher " + teacherId);
    }

    List<String> sets = lesson.studentSetIds();
    require(!sets.isEmpty(), prefix + "no student set");
    for (String setId : sets) {
      require(studentSetsById.containsKey(setId), prefix + "unknown student set " + setId);
    }
    for (int i = 0; i < sets.size(); i++) {
      for (int j = i + 1; j < sets.size(); j++) {
        require(
            !overlaps(sets.get(i), sets.get(j)),
            prefix + "student sets " + sets.get(i) + " and " + sets.get(j) + " overlap");
      }
    }

    require(!lesson.sessionLengths().isEmpty(), prefix + "no session");
    for (int length : lesson.sessionLengths()) {
      require(length == 1 || length == 2, prefix + "session length " + length + " is not 1 or 2");
    }
    lesson.roomType().ifPresent(type -> require(!type.isBlank(), prefix + "blank room type"));
  }

  private void checkBlock(SimultaneousBlock block) {
    String prefix = "Block " + block.id() + ": ";
    require(block.lessonIds().size() >= 2, prefix + "fewer than 2 lessons");
    List<Integer> lengths = null;
    for (String lessonId : block.lessonIds()) {
      Lesson lesson = lessonsById.get(lessonId);
      require(lesson != null, prefix + "unknown lesson " + lessonId);
      require(
          blocksByLesson.put(lessonId, block) == null,
          prefix + "lesson " + lessonId + " is already in a block");
      List<Integer> sorted = lesson.sessionLengths().stream().sorted().toList();
      require(
          lengths == null || lengths.equals(sorted),
          prefix + "session lengths of lesson " + lessonId + " differ");
      lengths = sorted;
    }
  }

  private void checkPin(Pin pin) {
    String prefix = "Pin of session " + pin.session() + ": ";
    Session session = sessionsById.get(pin.session());
    require(session != null, prefix + "unknown session");
    require(pinsBySession.put(pin.session(), pin) == null, prefix + "two pins");
    require(
        timeGrid.contains(pin.start()), prefix + "start " + pin.start() + " is outside the grid");
    pin.roomId()
        .ifPresent(roomId -> {
          require(roomsById.containsKey(roomId), prefix + "unknown room " + roomId);
          require(
              session.lesson().roomType().isPresent(),
              prefix + "room " + roomId + " on a lesson without Room type");
        });
  }

  public TimeGrid timeGrid() {
    return timeGrid;
  }

  public List<Teacher> teachers() {
    return teachers;
  }

  public List<StudentGroup> studentSets() {
    return studentSets;
  }

  public List<Room> rooms() {
    return rooms;
  }

  public List<Subject> subjects() {
    return subjects;
  }

  public List<Lesson> lessons() {
    return lessons;
  }

  public List<SimultaneousBlock> blocks() {
    return blocks;
  }

  public List<Pin> pins() {
    return pins;
  }

  public SoftWeights weights() {
    return weights;
  }

  public Optional<Timetable> reference() {
    return reference;
  }

  /** All Sessions, in Lesson order. */
  public List<Session> sessions() {
    return sessions;
  }

  public Optional<Teacher> teacher(String id) {
    return Optional.ofNullable(teachersById.get(id));
  }

  public Optional<StudentGroup> studentSet(String id) {
    return Optional.ofNullable(studentSetsById.get(id));
  }

  public Optional<Room> room(String id) {
    return Optional.ofNullable(roomsById.get(id));
  }

  public Optional<Subject> subject(String id) {
    return Optional.ofNullable(subjectsById.get(id));
  }

  public Optional<Lesson> lesson(String id) {
    return Optional.ofNullable(lessonsById.get(id));
  }

  public Optional<Session> session(SessionId id) {
    return Optional.ofNullable(sessionsById.get(id));
  }

  /** The Simultaneous block of a Lesson, if any. */
  public Optional<SimultaneousBlock> blockOf(String lessonId) {
    return Optional.ofNullable(blocksByLesson.get(lessonId));
  }

  public Optional<Pin> pinOf(SessionId id) {
    return Optional.ofNullable(pinsBySession.get(id));
  }

  /** Whether two Student sets may share students (ADR-0003). */
  public boolean overlaps(String a, String b) {
    StudentGroup first = knownStudentSet(a);
    StudentGroup second = knownStudentSet(b);
    if (a.equals(b)
        || first.parentId().equals(Optional.of(b))
        || second.parentId().equals(Optional.of(a))) {
      return true;
    }
    return !first.isClassGroup()
        && first.parentId().equals(second.parentId())
        && !first.division().equals(second.division());
  }

  private StudentGroup knownStudentSet(String id) {
    StudentGroup set = studentSetsById.get(id);
    require(set != null, "Unknown student set " + id);
    return set;
  }
}
