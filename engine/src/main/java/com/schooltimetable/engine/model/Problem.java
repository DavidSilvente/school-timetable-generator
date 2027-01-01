package com.schooltimetable.engine.model;

import com.schooltimetable.engine.model.InvalidProblemException.Code;
import java.util.ArrayList;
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
 * an {@link InvalidProblemException} naming the offending id. The Reference timetable is not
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
  private final List<SpreadRule> spreadRules;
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
    this(
        timeGrid,
        teachers,
        studentSets,
        rooms,
        subjects,
        lessons,
        blocks,
        pins,
        weights,
        reference,
        List.of());
  }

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
      Optional<Timetable> reference,
      List<SpreadRule> spreadRules) {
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
    this.spreadRules = List.copyOf(spreadRules);

    require(timeGrid.dayCount() > 0, Code.TIME_GRID_NO_DAYS, "Time grid: days are empty");
    require(timeGrid.periodCount() > 0, Code.TIME_GRID_NO_PERIODS, "Time grid: periods are empty");
    teachersById = index("Teacher", this.teachers, Teacher::id);
    studentSetsById = index("Student set", this.studentSets, StudentGroup::id);
    roomsById = index("Room", this.rooms, Room::id);
    subjectsById = index("Subject", this.subjects, Subject::id);
    lessonsById = index("Lesson", this.lessons, Lesson::id);
    index("Block", this.blocks, SimultaneousBlock::id);
    index("Spread rule", this.spreadRules, SpreadRule::id);

    this.teachers.forEach(this::checkTeacher);
    this.studentSets.forEach(this::checkStudentSet);
    this.rooms.forEach(this::checkRoom);
    this.lessons.forEach(this::checkLesson);
    this.sessions = this.lessons.stream().flatMap(l -> l.sessions().stream()).toList();
    this.sessions.forEach(s -> sessionsById.put(s.id(), s));
    this.blocks.forEach(this::checkBlock);
    this.pins.forEach(this::checkPin);
    this.spreadRules.forEach(this::checkSpreadRule);
  }

  private static void require(boolean condition, Code code, String message, Object... params) {
    if (!condition) {
      throw new InvalidProblemException(code, message, params);
    }
  }

  private static <T> Map<String, T> index(String kind, List<T> items, Function<T, String> id) {
    Map<String, T> byId = new LinkedHashMap<>();
    for (T item : items) {
      require(
          byId.put(id.apply(item), item) == null,
          Code.DUPLICATE_ID,
          "%s %s: duplicate id".formatted(kind, id.apply(item)),
          "kind",
          kind,
          "id",
          id.apply(item));
    }
    return Collections.unmodifiableMap(byId);
  }

  private void checkTeacher(Teacher teacher) {
    List<Set<Slot>> all = new ArrayList<>(List.of(teacher.unavailable(), teacher.undesired()));
    teacher.undesiredSets().forEach(set -> all.add(set.slots()));
    for (Set<Slot> slots : all) {
      for (Slot slot : slots) {
        require(
            timeGrid.contains(slot),
            Code.TEACHER_SLOT_OUTSIDE_GRID,
            "Teacher %s: slot %s is outside the grid".formatted(teacher.id(), slot),
            "id",
            teacher.id(),
            "day",
            slot.day(),
            "period",
            slot.period());
      }
    }
  }

  private void checkStudentSet(StudentGroup set) {
    String id = set.id();
    String prefix = "Student set " + id + ": ";
    require(
        set.size() > 0,
        Code.STUDENT_SET_SIZE_NOT_POSITIVE,
        prefix + "size must be positive",
        "id",
        id);
    if (set.isClassGroup()) {
      // Only engine callers build these, so there is no user-facing Code for them yet.
      for (UndesiredSet undesired : set.undesiredSets()) {
        for (Slot slot : undesired.slots()) {
          if (!timeGrid.contains(slot)) {
            throw new IllegalArgumentException(prefix + "slot " + slot + " is outside the grid");
          }
        }
      }
      return;
    }
    String parentId = set.parentId().orElseThrow();
    StudentGroup parent = studentSetsById.get(parentId);
    require(
        parent != null,
        Code.STUDENT_SET_UNKNOWN_PARENT,
        prefix + "unknown parent " + parentId,
        "id",
        id,
        "parentId",
        parentId);
    require(
        parent.isClassGroup(),
        Code.STUDENT_SET_PARENT_IS_SUBGROUP,
        prefix + "parent " + parentId + " is a Subgroup",
        "id",
        id,
        "parentId",
        parentId);
    require(
        !set.division().orElse("").isBlank(),
        Code.STUDENT_SET_BLANK_DIVISION,
        prefix + "blank Division",
        "id",
        id);
    require(
        set.size() <= parent.size(),
        Code.STUDENT_SET_LARGER_THAN_PARENT,
        prefix + "larger than its Class group " + parentId,
        "id",
        id,
        "parentId",
        parentId);
  }

  private void checkRoom(Room room) {
    require(
        room.capacity() > 0,
        Code.ROOM_CAPACITY_NOT_POSITIVE,
        "Room %s: capacity must be positive".formatted(room.id()),
        "id",
        room.id());
    require(
        !room.type().isBlank(),
        Code.ROOM_BLANK_TYPE,
        "Room %s: blank type".formatted(room.id()),
        "id",
        room.id());
  }

  private void checkLesson(Lesson lesson) {
    String id = lesson.id();
    String prefix = "Lesson " + id + ": ";
    require(
        subjectsById.containsKey(lesson.subjectId()),
        Code.LESSON_UNKNOWN_SUBJECT,
        prefix + "unknown subject " + lesson.subjectId(),
        "id",
        id,
        "subjectId",
        lesson.subjectId());

    require(
        !lesson.teacherIds().isEmpty(), Code.LESSON_NO_TEACHER, prefix + "no teacher", "id", id);
    Set<String> seen = new HashSet<>();
    for (String teacherId : lesson.teacherIds()) {
      require(
          teachersById.containsKey(teacherId),
          Code.LESSON_UNKNOWN_TEACHER,
          prefix + "unknown teacher " + teacherId,
          "id",
          id,
          "teacherId",
          teacherId);
      require(
          seen.add(teacherId),
          Code.LESSON_REPEATED_TEACHER,
          prefix + "repeated teacher " + teacherId,
          "id",
          id,
          "teacherId",
          teacherId);
    }

    List<String> sets = lesson.studentSetIds();
    require(!sets.isEmpty(), Code.LESSON_NO_STUDENT_SET, prefix + "no student set", "id", id);
    for (String setId : sets) {
      require(
          studentSetsById.containsKey(setId),
          Code.LESSON_UNKNOWN_STUDENT_SET,
          prefix + "unknown student set " + setId,
          "id",
          id,
          "studentSetId",
          setId);
    }
    for (int i = 0; i < sets.size(); i++) {
      for (int j = i + 1; j < sets.size(); j++) {
        require(
            !overlaps(sets.get(i), sets.get(j)),
            Code.LESSON_OVERLAPPING_STUDENT_SETS,
            prefix + "student sets " + sets.get(i) + " and " + sets.get(j) + " overlap",
            "id",
            id,
            "studentSetId",
            sets.get(i),
            "otherStudentSetId",
            sets.get(j));
      }
    }

    require(
        !lesson.sessionLengths().isEmpty(),
        Code.LESSON_NO_SESSION,
        prefix + "no session",
        "id",
        id);
    for (int length : lesson.sessionLengths()) {
      require(
          length == 1 || length == 2,
          Code.LESSON_INVALID_SESSION_LENGTH,
          prefix + "session length " + length + " is not 1 or 2",
          "id",
          id,
          "length",
          length);
    }
    for (String type : lesson.roomTypes()) {
      require(!type.isBlank(), Code.LESSON_BLANK_ROOM_TYPE, prefix + "blank room type", "id", id);
    }
  }

  private void checkBlock(SimultaneousBlock block) {
    String id = block.id();
    String prefix = "Block " + id + ": ";
    require(
        block.lessonIds().size() >= 2,
        Code.BLOCK_TOO_FEW_LESSONS,
        prefix + "fewer than 2 lessons",
        "id",
        id);
    List<Integer> lengths = null;
    for (String lessonId : block.lessonIds()) {
      Lesson lesson = lessonsById.get(lessonId);
      require(
          lesson != null,
          Code.BLOCK_UNKNOWN_LESSON,
          prefix + "unknown lesson " + lessonId,
          "id",
          id,
          "lessonId",
          lessonId);
      require(
          blocksByLesson.put(lessonId, block) == null,
          Code.BLOCK_LESSON_IN_ANOTHER_BLOCK,
          prefix + "lesson " + lessonId + " is already in a block",
          "id",
          id,
          "lessonId",
          lessonId);
      List<Integer> sorted = lesson.sessionLengths().stream().sorted().toList();
      require(
          lengths == null || lengths.equals(sorted),
          Code.BLOCK_SESSION_LENGTHS_DIFFER,
          prefix + "session lengths of lesson " + lessonId + " differ",
          "id",
          id,
          "lessonId",
          lessonId);
      lengths = sorted;
    }
  }

  private void checkPin(Pin pin) {
    String lessonId = pin.session().lessonId();
    int index = pin.session().index();
    String prefix = "Pin of session " + pin.session() + ": ";
    Session session = sessionsById.get(pin.session());
    require(
        session != null,
        Code.PIN_UNKNOWN_SESSION,
        prefix + "unknown session",
        "lessonId",
        lessonId,
        "index",
        index);
    require(
        pinsBySession.put(pin.session(), pin) == null,
        Code.PIN_DUPLICATE,
        prefix + "two pins",
        "lessonId",
        lessonId,
        "index",
        index);
    require(
        timeGrid.contains(pin.start()),
        Code.PIN_START_OUTSIDE_GRID,
        prefix + "start " + pin.start() + " is outside the grid",
        "lessonId",
        lessonId,
        "index",
        index,
        "day",
        pin.start().day(),
        "period",
        pin.start().period());
    for (int role = 0; role < pin.roomIds().size(); role++) {
      if (pin.roomIds().get(role).isEmpty()) {
        continue;
      }
      String roomId = pin.roomIds().get(role).get();
      require(
          roomsById.containsKey(roomId),
          Code.PIN_UNKNOWN_ROOM,
          prefix + "unknown room " + roomId,
          "lessonId",
          lessonId,
          "index",
          index,
          "roomId",
          roomId);
      int roles = session.lesson().roomTypes().size();
      require(
          roles > 0,
          Code.PIN_ROOM_WITHOUT_ROOM_TYPE,
          prefix + "room " + roomId + " on a lesson without Room type",
          "lessonId",
          lessonId,
          "index",
          index,
          "roomId",
          roomId);
      // Only engine callers build such a Pin, so there is no user-facing Code for it.
      if (role >= roles) {
        throw new IllegalArgumentException(
            prefix + "room " + roomId + " for role " + (role + 1) + " of " + roles);
      }
    }
  }

  private void checkSpreadRule(SpreadRule rule) {
    String prefix = "Spread rule " + rule.id() + ": ";
    Set<String> seen = new HashSet<>();
    for (String lessonId : rule.lessonIds()) {
      require(
          lessonsById.containsKey(lessonId),
          Code.SPREAD_RULE_UNKNOWN_LESSON,
          prefix + "unknown lesson " + lessonId,
          "id",
          rule.id(),
          "lessonId",
          lessonId);
      require(
          seen.add(lessonId),
          Code.SPREAD_RULE_REPEATED_LESSON,
          prefix + "repeated lesson " + lessonId,
          "id",
          rule.id(),
          "lessonId",
          lessonId);
    }
    for (SpreadRule.Limit limit : rule.limits()) {
      for (int day : limit.days()) {
        require(
            day >= 0 && day < timeGrid.dayCount(),
            Code.SPREAD_RULE_DAY_OUTSIDE_GRID,
            prefix + "day " + day + " is outside the grid",
            "id",
            rule.id(),
            "day",
            day);
      }
    }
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

  public List<SpreadRule> spreadRules() {
    return spreadRules;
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
    require(set != null, Code.UNKNOWN_STUDENT_SET, "Unknown student set " + id, "studentSetId", id);
    return set;
  }
}
