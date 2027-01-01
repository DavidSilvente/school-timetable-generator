package com.schooltimetable.engine.validation;

import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Deterministic checks run before solving (PRD FR-3). Each is a necessary condition of H1–H10, so a
 * Problem with a solution gets no Finding. Findings come in {@link Check} order, then by ids.
 */
public final class PreValidator {

  private final Problem problem;
  private final TimeGrid grid;
  private final List<Teacher> teachers;
  private final List<Lesson> lessons;
  private final List<Session> sessions;
  private final List<Pin> pins;
  private final List<Finding> findings = new ArrayList<>();

  private PreValidator(Problem problem) {
    this.problem = problem;
    this.grid = problem.timeGrid();
    this.teachers = problem.teachers().stream().sorted(Comparator.comparing(Teacher::id)).toList();
    this.lessons = problem.lessons().stream().sorted(Comparator.comparing(Lesson::id)).toList();
    this.sessions = lessons.stream().flatMap(l -> l.sessions().stream()).toList();
    this.pins = problem.pins().stream().sorted(Comparator.comparing(Pin::session)).toList();
  }

  public static List<Finding> check(Problem problem) {
    PreValidator validator = new PreValidator(problem);
    validator.loads();
    validator.rooms();
    validator.starts();
    validator.pins();
    // Stable: within one Check the findings keep the id order they were found in.
    return validator.findings.stream().sorted(Comparator.comparing(Finding::check)).toList();
  }

  private void loads() {
    int slots = grid.dayCount() * grid.periodCount();
    for (Teacher teacher : teachers) {
      List<Session> taught = taughtBy(teacher);
      List<String> ids = List.of(teacher.id());
      overload(
          Check.TEACHER_OVERLOAD,
          ids,
          List.of(),
          periods(taught),
          slots - teacher.unavailable().size());
      overload(
          Check.TEACHER_DOUBLES,
          ids,
          List.of(),
          doubles(taught),
          doubleStarts(slot -> !teacher.unavailable().contains(slot)));
    }
    for (List<String> cohort : cohorts()) {
      List<Session> attended =
          sessions.stream()
              .filter(s -> s.lesson().studentSetIds().stream().anyMatch(cohort::contains))
              .toList();
      overload(Check.CLASS_GROUP_OVERLOAD, List.of(), cohort, periods(attended), slots);
      overload(
          Check.CLASS_GROUP_DOUBLES,
          List.of(),
          cohort,
          doubles(attended),
          doubleStarts(slot -> true));
    }
  }

  private void overload(
      Check check,
      List<String> teacherIds,
      List<String> studentSetIds,
      int required,
      int available) {
    if (required > available) {
      add(
          check,
          teacherIds,
          studentSetIds,
          List.of(),
          List.of(),
          List.of(),
          List.of(),
          Optional.empty(),
          OptionalInt.of(required),
          OptionalInt.of(available),
          Optional.empty());
    }
  }

  private static int periods(List<Session> sessions) {
    return sessions.stream().mapToInt(Session::length).sum();
  }

  private static int doubles(List<Session> sessions) {
    return (int) sessions.stream().filter(s -> s.length() == 2).count();
  }

  /** The most disjoint Double periods that fit in the available Slots, over all Days. */
  private int doubleStarts(Predicate<Slot> available) {
    int pairs = 0;
    for (int day = 0; day < grid.dayCount(); day++) {
      // Greedy from the first Period is optimal: the candidate pairs form paths.
      for (int period = 0; period < grid.periodCount(); period++) {
        Slot start = new Slot(day, period);
        if (grid.fits(start, 2) && grid.occupied(start, 2).stream().allMatch(available)) {
          pairs++;
          period++;
        }
      }
    }
    return pairs;
  }

  /**
   * The cohorts of every Class group (ADR-0003), each as the group followed by one Subgroup of
   * every Division.
   */
  private List<List<String>> cohorts() {
    List<StudentGroup> sets =
        problem.studentSets().stream().sorted(Comparator.comparing(StudentGroup::id)).toList();
    List<List<String>> all = new ArrayList<>();
    for (StudentGroup group : sets) {
      if (!group.isClassGroup()) {
        continue;
      }
      Map<String, List<String>> divisions =
          sets.stream()
              .filter(s -> s.parentId().equals(Optional.of(group.id())))
              .collect(
                  Collectors.groupingBy(
                      s -> s.division().orElseThrow(),
                      TreeMap::new,
                      Collectors.mapping(StudentGroup::id, Collectors.toList())));
      List<List<String>> cohorts = List.of(List.of(group.id()));
      for (List<String> subgroups : divisions.values()) {
        cohorts =
            cohorts.stream()
                .flatMap(cohort ->
                    subgroups.stream()
                        .map(subgroup -> {
                          List<String> extended = new ArrayList<>(cohort);
                          extended.add(subgroup);
                          return extended;
                        }))
                .toList();
      }
      all.addAll(cohorts);
    }
    return all;
  }

  private void rooms() {
    Map<String, List<Session>> byType = new TreeMap<>();
    for (Lesson lesson : lessons) {
      for (String type : lesson.roomTypes()) {
        byType.computeIfAbsent(type, t -> new ArrayList<>()).addAll(lesson.sessions());
      }
      lesson.roomTypes().stream().distinct().forEach(type -> roomFits(lesson, type));
    }
    byType.forEach((type, demanding) -> {
      List<String> roomIds = roomsOfType(type).stream().map(Room::id).sorted().toList();
      int available = roomIds.size() * grid.dayCount() * grid.periodCount();
      // Without any Room of the type, ROOM_TYPE_MISSING already reports it.
      if (!roomIds.isEmpty() && periods(demanding) > available) {
        add(
            Check.ROOM_TYPE_OVERLOAD,
            List.of(),
            List.of(),
            roomIds,
            List.of(),
            List.of(),
            List.of(),
            Optional.of(type),
            OptionalInt.of(periods(demanding)),
            OptionalInt.of(available),
            Optional.empty());
      }
    });
  }

  /** Whether the Problem has enough Rooms of the type, large enough, for the Lesson's roles. */
  private void roomFits(Lesson lesson, String type) {
    OptionalInt largest = roomsOfType(type).stream().mapToInt(Room::capacity).max();
    if (largest.isEmpty()) {
      add(
          Check.ROOM_TYPE_MISSING,
          List.of(),
          List.of(),
          List.of(),
          List.of(lesson.id()),
          List.of(),
          List.of(),
          Optional.of(type),
          OptionalInt.empty(),
          OptionalInt.empty(),
          Optional.empty());
    } else if (largest.getAsInt() < students(lesson)) {
      add(
          Check.ROOM_CAPACITY_MISSING,
          List.of(),
          lesson.studentSetIds().stream().sorted().toList(),
          List.of(),
          List.of(lesson.id()),
          List.of(),
          List.of(),
          Optional.of(type),
          OptionalInt.of(students(lesson)),
          largest,
          Optional.empty());
    } else {
      // The roles of a Session need distinct Rooms (H3), and a role takes only its type.
      int roles = Collections.frequency(lesson.roomTypes(), type);
      List<String> fitting =
          roomsOfType(type).stream()
              .filter(r -> r.capacity() >= students(lesson))
              .map(Room::id)
              .sorted()
              .toList();
      if (roles > fitting.size()) {
        add(
            Check.ROOM_TYPE_OVERLOAD,
            List.of(),
            List.of(),
            fitting,
            List.of(lesson.id()),
            List.of(),
            List.of(),
            Optional.of(type),
            OptionalInt.of(roles),
            OptionalInt.of(fitting.size()),
            Optional.empty());
      }
    }
  }

  private List<Room> roomsOfType(String type) {
    return problem.rooms().stream().filter(r -> r.type().equals(type)).toList();
  }

  private int students(Lesson lesson) {
    return lesson.studentSetIds().stream()
        .mapToInt(id -> problem.studentSet(id).orElseThrow().size())
        .sum();
  }

  private void starts() {
    for (Session session : sessions) {
      if (availableStarts(session.lesson(), session.length()).isEmpty()) {
        add(
            Check.SESSION_WITHOUT_START,
            teacherIds(List.of(session.lesson())),
            List.of(),
            List.of(),
            List.of(session.lesson().id()),
            List.of(),
            List.of(session.id()),
            Optional.empty(),
            OptionalInt.empty(),
            OptionalInt.empty(),
            Optional.empty());
      }
    }
    for (SimultaneousBlock block :
        problem.blocks().stream().sorted(Comparator.comparing(SimultaneousBlock::id)).toList()) {
      List<Lesson> members =
          lessons.stream().filter(l -> block.lessonIds().contains(l.id())).toList();
      for (int length : new TreeSet<>(members.get(0).sessionLengths())) {
        List<Slot> common = new ArrayList<>(availableStarts(members.get(0), length));
        members.forEach(l -> common.retainAll(availableStarts(l, length)));
        if (common.isEmpty()) {
          add(
              Check.BLOCK_WITHOUT_COMMON_START,
              teacherIds(members),
              List.of(),
              List.of(),
              members.stream().map(Lesson::id).toList(),
              List.of(block.id()),
              members.stream()
                  .flatMap(l -> l.sessions().stream())
                  .filter(s -> s.length() == length)
                  .map(Session::id)
                  .toList(),
              Optional.empty(),
              OptionalInt.empty(),
              OptionalInt.empty(),
              Optional.empty());
        }
      }
    }
  }

  /** The starts where a Session of the Lesson fits (H10) with all its Teachers available (H5). */
  private List<Slot> availableStarts(Lesson lesson, int length) {
    List<Slot> starts = new ArrayList<>();
    for (int day = 0; day < grid.dayCount(); day++) {
      for (int period = 0; period < grid.periodCount(); period++) {
        Slot start = new Slot(day, period);
        if (grid.fits(start, length)
            && lesson.teacherIds().stream()
                .map(id -> problem.teacher(id).orElseThrow())
                .allMatch(t ->
                    grid.occupied(start, length).stream().noneMatch(t.unavailable()::contains))) {
          starts.add(start);
        }
      }
    }
    return starts;
  }

  private void pins() {
    for (int i = 0; i < pins.size(); i++) {
      Pin pin = pins.get(i);
      Session session = problem.session(pin.session()).orElseThrow();
      pinUnavailable(pin, session);
      if (!grid.fits(pin.start(), session.length())) {
        add(
            Check.PIN_DOES_NOT_FIT,
            List.of(),
            List.of(),
            List.of(),
            List.of(session.lesson().id()),
            List.of(),
            List.of(session.id()),
            Optional.empty(),
            OptionalInt.empty(),
            OptionalInt.empty(),
            Optional.of(pin.start()));
      }
      pinRoom(pin, session);
      for (Pin other : pins.subList(i + 1, pins.size())) {
        pinClash(pin, session, other, problem.session(other.session()).orElseThrow());
      }
    }
  }

  private void pinUnavailable(Pin pin, Session session) {
    for (String teacherId : teacherIds(List.of(session.lesson()))) {
      Teacher teacher = problem.teacher(teacherId).orElseThrow();
      grid.occupied(pin.start(), session.length()).stream()
          .filter(teacher.unavailable()::contains)
          .findFirst()
          .ifPresent(slot ->
              add(
                  Check.PIN_UNAVAILABLE,
                  List.of(teacherId),
                  List.of(),
                  List.of(),
                  List.of(session.lesson().id()),
                  List.of(),
                  List.of(session.id()),
                  Optional.empty(),
                  OptionalInt.empty(),
                  OptionalInt.empty(),
                  Optional.of(slot)));
    }
  }

  private void pinRoom(Pin pin, Session session) {
    Set<String> taken = new HashSet<>();
    for (int role = 0; role < pin.roomIds().size(); role++) {
      if (pin.roomIds().get(role).isEmpty()) {
        continue;
      }
      // Problem rejects a pinned Room on a role the Lesson does not have.
      String type = session.lesson().roomTypes().get(role);
      Room room = problem.room(pin.roomIds().get(role).get()).orElseThrow();
      boolean wrongType = !room.type().equals(type);
      int students = students(session.lesson());
      boolean tooSmall = room.capacity() < students;
      // A Room given to an earlier role cannot take this one too (H3).
      boolean repeated = !taken.add(room.id());
      if (wrongType || tooSmall || repeated) {
        // The numbers are given only when the Room is too small.
        add(
            Check.PIN_ROOM_INVALID,
            List.of(),
            List.of(),
            List.of(room.id()),
            List.of(session.lesson().id()),
            List.of(),
            List.of(session.id()),
            Optional.of(type),
            tooSmall ? OptionalInt.of(students) : OptionalInt.empty(),
            tooSmall ? OptionalInt.of(room.capacity()) : OptionalInt.empty(),
            Optional.empty());
      }
    }
  }

  /** One Finding per resource the two pinned Sessions share: Teacher, students or Room. */
  private void pinClash(Pin first, Session a, Pin second, Session b) {
    List<Slot> occupiedByB = grid.occupied(second.start(), b.length());
    Optional<Slot> shared =
        grid.occupied(first.start(), a.length()).stream()
            .filter(s -> grid.contains(s) && occupiedByB.contains(s))
            .findFirst();
    if (shared.isEmpty()) {
      return;
    }
    for (String teacherId : teacherIds(List.of(a.lesson()))) {
      if (b.lesson().teacherIds().contains(teacherId)) {
        addPinClash(a, b, shared, List.of(teacherId), List.of(), List.of());
      }
    }
    TreeSet<String> students = new TreeSet<>();
    for (String x : a.lesson().studentSetIds()) {
      for (String y : b.lesson().studentSetIds()) {
        if (problem.overlaps(x, y)) {
          students.add(x);
          students.add(y);
        }
      }
    }
    if (!students.isEmpty()) {
      addPinClash(a, b, shared, List.of(), List.copyOf(students), List.of());
    }
    first.roomIds().stream()
        .flatMap(Optional::stream)
        .distinct()
        .filter(room -> second.roomIds().contains(Optional.of(room)))
        .forEach(room -> addPinClash(a, b, shared, List.of(), List.of(), List.of(room)));
  }

  private void addPinClash(
      Session a,
      Session b,
      Optional<Slot> slot,
      List<String> teacherIds,
      List<String> studentSetIds,
      List<String> roomIds) {
    add(
        Check.PIN_CLASH,
        teacherIds,
        studentSetIds,
        roomIds,
        List.of(a.lesson().id(), b.lesson().id()).stream().distinct().toList(),
        List.of(),
        List.of(a.id(), b.id()),
        Optional.empty(),
        OptionalInt.empty(),
        OptionalInt.empty(),
        slot);
  }

  private List<Session> taughtBy(Teacher teacher) {
    return sessions.stream().filter(s -> s.lesson().teacherIds().contains(teacher.id())).toList();
  }

  private static List<String> teacherIds(List<Lesson> lessons) {
    return lessons.stream().flatMap(l -> l.teacherIds().stream()).distinct().sorted().toList();
  }

  private void add(
      Check check,
      List<String> teacherIds,
      List<String> studentSetIds,
      List<String> roomIds,
      List<String> lessonIds,
      List<String> blockIds,
      List<SessionId> sessionIds,
      Optional<String> roomType,
      OptionalInt required,
      OptionalInt available,
      Optional<Slot> slot) {
    findings.add(
        new Finding(
            check,
            teacherIds,
            studentSetIds,
            roomIds,
            lessonIds,
            blockIds,
            sessionIds,
            roomType,
            required,
            available,
            slot));
  }
}
