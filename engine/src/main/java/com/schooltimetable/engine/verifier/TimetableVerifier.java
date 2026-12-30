package com.schooltimetable.engine.verifier;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.Timetable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;

/** Evaluates a Timetable against H1–H13 and S1–S6 by counting, independent of any solver. */
public final class TimetableVerifier {

  private final Problem problem;
  private final List<HardViolation> violations = new ArrayList<>();

  /** The first Assignment in list order of each known Session. */
  private final Map<SessionId, Assignment> assigned = new LinkedHashMap<>();

  private final Set<SessionId> duplicated = new LinkedHashSet<>();

  /** The Sessions of {@code assigned} that fit at their start, per occupied Slot. */
  private final Map<Slot, List<Session>> occupants = new TreeMap<>();

  private final List<SoftPenalty> penalties = new ArrayList<>();
  private final Map<SoftPenalty, List<SessionId>> causes = new HashMap<>();

  private TimetableVerifier(Problem problem) {
    this.problem = problem;
  }

  public static VerificationReport verify(Problem problem, Timetable timetable) {
    return new TimetableVerifier(problem).report(timetable);
  }

  private VerificationReport report(Timetable timetable) {
    readAssignments(timetable);
    for (Session session : problem.sessions()) {
      checkSession(session);
    }
    occupants.forEach(this::checkOccupiedSlot);
    problem.blocks().forEach(this::checkBlock);
    scoreGaps();
    scoreSpread();
    problem.spreadRules().forEach(this::applySpreadRule);
    scoreUndesiredSlots();
    scoreChanges();
    problem.teachers().forEach(this::checkLimits);
    return new VerificationReport(violations, new SoftScore(penalties, causes));
  }

  private void readAssignments(Timetable timetable) {
    for (Assignment assignment : timetable.assignments()) {
      SessionId id = assignment.session();
      if (problem.session(id).isEmpty()) {
        add(HardConstraint.SESSION_ASSIGNMENT, id, List.of(), Optional.of(assignment.start()));
      } else if (assigned.putIfAbsent(id, assignment) != null) {
        duplicated.add(id);
      }
    }
    duplicated.forEach(
        id -> add(HardConstraint.SESSION_ASSIGNMENT, id, List.of(), Optional.empty()));
  }

  private void checkSession(Session session) {
    Assignment assignment = assigned.get(session.id());
    if (assignment == null) {
      add(HardConstraint.SESSION_ASSIGNMENT, session.id(), List.of(), Optional.empty());
      return;
    }
    if (fits(session)) {
      for (Slot slot : problem.timeGrid().occupied(assignment.start(), session.length())) {
        occupants.computeIfAbsent(slot, s -> new ArrayList<>()).add(session);
      }
    } else {
      add(HardConstraint.SESSION_FIT, session.id(), List.of(), Optional.of(assignment.start()));
    }
    checkRoom(session, assignment);
    checkPin(session, assignment);
  }

  private boolean fits(Session session) {
    Assignment assignment = assigned.get(session.id());
    return assignment != null && problem.timeGrid().fits(assignment.start(), session.length());
  }

  private void checkRoom(Session session, Assignment assignment) {
    Lesson lesson = session.lesson();
    List<String> types = lesson.roomTypes();
    List<String> roomIds = assignment.roomIds();
    Optional<Slot> start = Optional.of(assignment.start());
    for (int role = 0; role < Math.max(types.size(), roomIds.size()); role++) {
      Optional<String> roomId =
          role < roomIds.size() ? Optional.of(roomIds.get(role)) : Optional.empty();
      Optional<Room> room = roomId.flatMap(problem::room);
      List<String> resources = roomId.stream().toList();

      // H7: a required Room that is absent, unknown or of another type, or a Room beyond the
      // roles of the Lesson.
      if (role >= types.size() || !room.map(Room::type).equals(Optional.of(types.get(role)))) {
        add(HardConstraint.ROOM_TYPE, session.id(), resources, start);
      }
      if (role < types.size() && room.isPresent() && room.get().capacity() < students(lesson)) {
        add(HardConstraint.ROOM_CAPACITY, session.id(), resources, start);
      }
    }
  }

  private long students(Lesson lesson) {
    return lesson.studentSetIds().stream()
        .mapToLong(id -> problem.studentSet(id).orElseThrow().size())
        .sum();
  }

  /**
   * H8. The violation reports what the Pin requires (its start and its Rooms, if any); the assigned
   * values are in the Timetable.
   */
  private void checkPin(Session session, Assignment assignment) {
    problem
        .pinOf(session.id())
        .ifPresent(pin -> {
          boolean otherRoom =
              IntStream.range(0, pin.roomIds().size())
                  .anyMatch(role ->
                      pin.roomIds().get(role).isPresent()
                          && !pin.roomIds().get(role).equals(roomAt(assignment, role)));
          if (otherRoom || !pin.start().equals(assignment.start())) {
            add(
                HardConstraint.PIN,
                session.id(),
                pin.roomIds().stream().flatMap(Optional::stream).toList(),
                Optional.of(pin.start()));
          }
        });
  }

  private static Optional<String> roomAt(Assignment assignment, int role) {
    return role < assignment.roomIds().size()
        ? Optional.of(assignment.roomIds().get(role))
        : Optional.empty();
  }

  /** Checks one occupied Slot: H1 Teacher clash, H5 Teacher availability, H3 and H2 clashes. */
  private void checkOccupiedSlot(Slot slot, List<Session> sessions) {
    Map<String, List<Session>> byTeacher = new TreeMap<>();
    Map<String, List<Session>> byRoom = new TreeMap<>();
    for (Session session : sessions) {
      for (String teacherId : session.lesson().teacherIds()) {
        byTeacher.computeIfAbsent(teacherId, id -> new ArrayList<>()).add(session);
      }
      // A Room beyond the roles of the Lesson is an H7 violation and occupies nothing. A Room
      // holding two roles of the Session is listed twice, which is an H3 clash.
      assigned.get(session.id()).roomIds().stream()
          .limit(session.lesson().roomTypes().size())
          .filter(id -> problem.room(id).isPresent())
          .forEach(id -> byRoom.computeIfAbsent(id, r -> new ArrayList<>()).add(session));
    }
    byTeacher.forEach((teacherId, taught) -> {
      addClash(HardConstraint.TEACHER_CLASH, slot, List.of(teacherId), taught);
      checkAvailability(problem.teacher(teacherId).orElseThrow(), slot, taught);
    });
    byRoom.forEach((roomId, held) -> {
      if (held.size() > 1) {
        violations.add(
            new HardViolation(
                HardConstraint.ROOM_CLASH,
                ids(held).stream().distinct().toList(),
                List.of(roomId),
                Optional.of(slot)));
      }
    });
    checkStudentClashes(slot, sessions);
  }

  private void checkAvailability(Teacher teacher, Slot slot, List<Session> taught) {
    if (teacher.unavailable().contains(slot)) {
      violations.add(
          new HardViolation(
              HardConstraint.TEACHER_UNAVAILABLE,
              ids(taught),
              List.of(teacher.id()),
              Optional.of(slot)));
    }
  }

  /**
   * H2 for one Slot, reported once per clash:
   *
   * <ol>
   *   <li>a Class group taught whole: one violation naming the group, with every Session whose
   *       audience Overlaps it (its Subgroups included);
   *   <li>a Subgroup taught twice: one violation naming the Subgroup;
   *   <li>two Subgroups that Overlap (different Divisions): one violation naming both.
   * </ol>
   *
   * Subgroups of a Class group taught whole are left out of 2 and 3: case 1 already lists their
   * Sessions, and checking them again would report the same clash twice.
   */
  private void checkStudentClashes(Slot slot, List<Session> sessions) {
    Map<String, List<Session>> bySet = new TreeMap<>();
    for (Session session : sessions) {
      for (String setId : session.lesson().studentSetIds()) {
        bySet.computeIfAbsent(setId, id -> new ArrayList<>()).add(session);
      }
    }
    Set<String> wholeGroups = new TreeSet<>();
    for (String setId : bySet.keySet()) {
      if (studentSet(setId).isClassGroup()) {
        wholeGroups.add(setId);
        List<Session> sharing =
            sessions.stream().filter(session -> attends(session, setId)).toList();
        addClash(HardConstraint.STUDENT_CLASH, slot, List.of(setId), sharing);
      }
    }
    List<String> subgroupsOfSplitGroups =
        bySet.keySet().stream()
            .filter(
                id -> studentSet(id).parentId().filter(p -> !wholeGroups.contains(p)).isPresent())
            .toList();
    checkSubgroupClashes(slot, subgroupsOfSplitGroups, bySet);
  }

  private void checkSubgroupClashes(
      Slot slot, List<String> subgroups, Map<String, List<Session>> bySet) {
    for (int i = 0; i < subgroups.size(); i++) {
      String first = subgroups.get(i);
      addClash(HardConstraint.STUDENT_CLASH, slot, List.of(first), bySet.get(first));
      for (String second : subgroups.subList(i + 1, subgroups.size())) {
        if (problem.overlaps(first, second)) {
          Set<Session> both = new LinkedHashSet<>(bySet.get(first));
          both.addAll(bySet.get(second));
          addClash(HardConstraint.STUDENT_CLASH, slot, List.of(first, second), List.copyOf(both));
        }
      }
    }
  }

  private StudentGroup studentSet(String id) {
    return problem.studentSet(id).orElseThrow();
  }

  /** Whether any Student set of the Session overlaps {@code setId}. */
  private boolean attends(Session session, String setId) {
    return session.lesson().studentSetIds().stream().anyMatch(a -> problem.overlaps(a, setId));
  }

  private record Placement(Slot start, int length) implements Comparable<Placement> {

    private static final Comparator<Placement> ORDER =
        Comparator.comparing(Placement::start).thenComparingInt(Placement::length);

    @Override
    public int compareTo(Placement other) {
      return ORDER.compare(this, other);
    }
  }

  /**
   * H9 (S5.7). A Block with a Session that is unassigned, assigned twice or does not fit is skipped
   * on purpose: H4 or H10 already reports that Session, and comparing incomplete placements would
   * report the same fault again.
   */
  private void checkBlock(SimultaneousBlock block) {
    List<Session> sessions = new ArrayList<>();
    Set<List<Placement>> placements = new LinkedHashSet<>();
    for (String lessonId : block.lessonIds()) {
      List<Session> own = problem.lesson(lessonId).orElseThrow().sessions();
      if (!own.stream().allMatch(s -> fits(s) && !duplicated.contains(s.id()))) {
        return;
      }
      sessions.addAll(own);
      placements.add(
          own.stream()
              .map(s -> new Placement(assigned.get(s.id()).start(), s.length()))
              .sorted()
              .toList());
    }
    if (placements.size() > 1) {
      violations.add(
          new HardViolation(
              HardConstraint.BLOCK_SIMULTANEITY,
              ids(sessions),
              List.of(block.id()),
              Optional.empty()));
    }
  }

  private void scoreGaps() {
    for (Teacher teacher : problem.teachers()) {
      addGaps(
          EntityKind.TEACHER,
          teacher.id(),
          session -> session.lesson().teacherIds().contains(teacher.id()));
    }
    for (StudentGroup set : problem.studentSets()) {
      if (set.isClassGroup()) {
        addGaps(EntityKind.CLASS_GROUP, set.id(), session -> attends(session, set.id()));
      }
    }
  }

  /** Gaps of a Day by the span formula: last busy − first busy + 1 − busy Periods. */
  private void addGaps(EntityKind kind, String id, Predicate<Session> involves) {
    Map<Integer, List<Integer>> busy = new TreeMap<>();
    Map<Integer, List<Session>> attended = new TreeMap<>();
    occupants.forEach((slot, sessions) -> {
      List<Session> own = sessions.stream().filter(involves).toList();
      if (!own.isEmpty()) {
        busy.computeIfAbsent(slot.day(), d -> new ArrayList<>()).add(slot.period());
        attended.computeIfAbsent(slot.day(), d -> new ArrayList<>()).addAll(own);
      }
    });
    // Slots are iterated in order, so each Day's Periods are ascending.
    busy.forEach((day, periods) ->
        addPenalty(
            SoftConstraint.GAPS,
            kind,
            id,
            Optional.of(day),
            periods.get(periods.size() - 1) - periods.get(0) + 1 - periods.size(),
            attended.get(day)));
  }

  private void scoreSpread() {
    for (Lesson lesson : problem.lessons()) {
      Map<Integer, List<Session>> perDay = new TreeMap<>();
      for (Session session : lesson.sessions()) {
        if (fits(session)) {
          perDay
              .computeIfAbsent(assigned.get(session.id()).start().day(), d -> new ArrayList<>())
              .add(session);
        }
      }
      perDay.forEach((day, sessions) ->
          addPenalty(
              SoftConstraint.SPREAD,
              EntityKind.LESSON,
              lesson.id(),
              Optional.of(day),
              sessions.size() - 1,
              sessions));
    }
  }

  /** H13 for a hard rule, else its S2 Penalty. */
  private void applySpreadRule(SpreadRule rule) {
    List<Session> placed =
        rule.lessonIds().stream()
            .flatMap(id -> problem.lesson(id).orElseThrow().sessions().stream())
            .filter(this::fits)
            .toList();
    long deviation = 0;
    for (SpreadRule.Limit limit : rule.limits()) {
      deviation +=
          limit.deviation(
              placed.stream()
                  .filter(s -> limit.days().contains(assigned.get(s.id()).start().day()))
                  .count());
    }
    if (deviation == 0) {
      return;
    }
    if (rule.isHard()) {
      violations.add(
          new HardViolation(
              HardConstraint.SPREAD_RULE, ids(placed), List.of(rule.id()), Optional.empty()));
    } else {
      addPenalty(
          new SoftPenalty(
              SoftConstraint.SPREAD,
              EntityKind.SPREAD_RULE,
              rule.id(),
              Optional.empty(),
              Math.toIntExact(deviation),
              Math.multiplyExact(deviation, rule.weight().getAsInt())),
          placed);
    }
  }

  private void scoreUndesiredSlots() {
    for (Teacher teacher : problem.teachers()) {
      addUndesired(
          EntityKind.TEACHER,
          teacher.id(),
          session -> session.lesson().teacherIds().contains(teacher.id()),
          slot -> teacher.undesiredWeight(slot, problem.weights().undesiredSlots()));
    }
    for (StudentGroup set : problem.studentSets()) {
      if (set.isClassGroup()) {
        addUndesired(
            EntityKind.CLASS_GROUP,
            set.id(),
            session -> attends(session, set.id()),
            set::undesiredWeight);
      }
    }
  }

  /** One Penalty per Day; an occupied Period counts once, whatever the Sessions in it. */
  private void addUndesired(
      EntityKind kind, String id, Predicate<Session> involves, ToLongFunction<Slot> weight) {
    Map<Integer, Integer> periods = new TreeMap<>();
    Map<Integer, Long> cost = new TreeMap<>();
    Map<Integer, List<Session>> attended = new TreeMap<>();
    occupants.forEach((slot, sessions) -> {
      long slotWeight = weight.applyAsLong(slot);
      List<Session> own = sessions.stream().filter(involves).toList();
      if (slotWeight > 0 && !own.isEmpty()) {
        periods.merge(slot.day(), 1, Integer::sum);
        cost.merge(slot.day(), slotWeight, Long::sum);
        attended.computeIfAbsent(slot.day(), d -> new ArrayList<>()).addAll(own);
      }
    });
    periods.forEach((day, count) ->
        addPenalty(
            new SoftPenalty(
                SoftConstraint.UNDESIRED_SLOTS, kind, id, Optional.of(day), count, cost.get(day)),
            attended.get(day)));
  }

  private void scoreChanges() {
    Map<SessionId, Assignment> previous = new HashMap<>();
    problem
        .reference()
        .ifPresent(reference ->
            reference.assignments().forEach(a -> previous.putIfAbsent(a.session(), a)));
    for (Session session : problem.sessions()) {
      Assignment before = previous.get(session.id());
      if (before != null && fits(session) && changed(session, before)) {
        addPenalty(
            SoftConstraint.CHANGES,
            EntityKind.SESSION,
            session.id().toString(),
            Optional.empty(),
            1,
            List.of(session));
      }
    }
  }

  /** A role's Room counts only when the Lesson has the role and the Reference has its Room. */
  private boolean changed(Session session, Assignment before) {
    Assignment now = assigned.get(session.id());
    int referenced = Math.min(session.lesson().roomTypes().size(), before.roomIds().size());
    boolean otherRoom =
        IntStream.range(0, referenced)
            .anyMatch(role -> !roomAt(before, role).equals(roomAt(now, role)));
    return otherRoom || !before.start().equals(now.start());
  }

  /** H11, H12, S5 and S6: the busy Days of a Teacher and the busy Periods of each. */
  private void checkLimits(Teacher teacher) {
    if (teacher.limits().isEmpty()) {
      return;
    }
    // Slots are iterated in order, so each Day's are ascending; a clash fills a Slot once.
    Map<Integer, List<Slot>> busy = new TreeMap<>();
    Map<Integer, List<Session>> taught = new TreeMap<>();
    occupants.forEach((slot, sessions) -> {
      List<Session> own =
          sessions.stream().filter(s -> s.lesson().teacherIds().contains(teacher.id())).toList();
      if (!own.isEmpty()) {
        busy.computeIfAbsent(slot.day(), d -> new ArrayList<>()).add(slot);
        taught.computeIfAbsent(slot.day(), d -> new ArrayList<>()).addAll(own);
      }
    });
    for (TeacherLimit limit : teacher.limits()) {
      switch (limit.kind()) {
        case DAYS -> checkDays(teacher.id(), limit, busy.size(), taught);
        case PERIODS_PER_DAY ->
            busy.forEach((day, slots) -> checkPeriods(teacher.id(), limit, slots, taught.get(day)));
      }
    }
  }

  private void checkDays(
      String teacherId, TeacherLimit limit, int days, Map<Integer, List<Session>> taught) {
    int excess = limit.excess(days);
    if (excess == 0) {
      return;
    }
    List<Session> sessions = taught.values().stream().flatMap(List::stream).toList();
    if (limit.isHard()) {
      violations.add(
          new HardViolation(
              HardConstraint.TEACHER_MAX_DAYS,
              ids(sessions).stream().distinct().toList(),
              List.of(teacherId),
              Optional.empty()));
    } else {
      addExcess(
          SoftConstraint.TEACHER_MAX_DAYS, teacherId, Optional.empty(), excess, limit, sessions);
    }
  }

  private void checkPeriods(
      String teacherId, TeacherLimit limit, List<Slot> slots, List<Session> sessions) {
    int excess = limit.excess(slots.size());
    if (excess == 0) {
      return;
    }
    if (limit.isHard()) {
      violations.add(
          new HardViolation(
              HardConstraint.TEACHER_MAX_PERIODS,
              ids(sessions).stream().distinct().toList(),
              List.of(teacherId),
              Optional.of(slots.get(limit.maximum()))));
    } else {
      addExcess(
          SoftConstraint.TEACHER_MAX_PERIODS,
          teacherId,
          Optional.of(slots.get(0).day()),
          excess,
          limit,
          sessions);
    }
  }

  private void addExcess(
      SoftConstraint constraint,
      String teacherId,
      Optional<Integer> day,
      int excess,
      TeacherLimit limit,
      List<Session> sessions) {
    long cost = Math.multiplyFull(limit.weight().getAsInt(), excess);
    addPenalty(
        new SoftPenalty(constraint, EntityKind.TEACHER, teacherId, day, excess, cost), sessions);
  }

  private void addPenalty(
      SoftConstraint constraint,
      EntityKind kind,
      String id,
      Optional<Integer> day,
      int count,
      List<Session> sessions) {
    int weight = weight(constraint);
    if (count > 0 && weight > 0) {
      addPenalty(
          new SoftPenalty(constraint, kind, id, day, count, Math.multiplyFull(weight, count)),
          sessions);
    }
  }

  private void addPenalty(SoftPenalty penalty, List<Session> sessions) {
    penalties.add(penalty);
    // A Session occupying several Periods of the Day is listed once.
    causes.put(penalty, ids(sessions).stream().distinct().sorted().toList());
  }

  private int weight(SoftConstraint constraint) {
    return switch (constraint) {
      case GAPS -> problem.weights().gaps();
      case SPREAD -> problem.weights().spread();
      case UNDESIRED_SLOTS -> problem.weights().undesiredSlots();
      case CHANGES -> problem.weights().changes();
      // A Teacher limit carries its own weight.
      case TEACHER_MAX_DAYS, TEACHER_MAX_PERIODS ->
          throw new IllegalArgumentException("No Soft weight: " + constraint);
    };
  }

  private void addClash(
      HardConstraint constraint, Slot slot, List<String> resources, List<Session> sessions) {
    if (sessions.size() > 1) {
      violations.add(new HardViolation(constraint, ids(sessions), resources, Optional.of(slot)));
    }
  }

  private void add(
      HardConstraint constraint, SessionId session, List<String> resources, Optional<Slot> slot) {
    violations.add(new HardViolation(constraint, List.of(session), resources, slot));
  }

  private static List<SessionId> ids(List<Session> sessions) {
    return sessions.stream().map(Session::id).toList();
  }
}
