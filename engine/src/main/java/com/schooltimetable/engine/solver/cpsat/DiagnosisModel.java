package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Pin;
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
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.cpsat.SessionVariables.Vars;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The diagnosis mode of {@code docs/formalization.md} §5: domains not pruned by H5–H8, every group
 * of hard constraints enforced only if its literal holds, no objective. H1–H3 are linear over the
 * occupancy literals, as NoOverlap cannot be enforced by a literal. Constraints of groups that are
 * not included are not posted at all, which keeps the re-solves of the shrinking small.
 */
final class DiagnosisModel {

  private final Problem problem;
  private final CpModel model = new CpModel();
  private final SessionVariables variables;
  private final Map<ConflictGroup, BoolVar> literals = new LinkedHashMap<>();
  private final Map<SessionId, BoolVar> placed = new LinkedHashMap<>();

  private final Predicate<ConflictGroup> included;

  DiagnosisModel(Problem problem, Predicate<ConflictGroup> included) {
    this.problem = problem;
    this.included = included;
    this.variables = new SessionVariables(problem, model);
    problem.sessions().forEach(this::addSession);
    problem.teachers().forEach(this::addAvailability);
    problem.teachers().forEach(this::addLimits);
    problem.pins().forEach(this::addPin);
    problem.blocks().forEach(this::addBlock);
    problem.spreadRules().stream().filter(SpreadRule::isHard).forEach(this::addSpreadRule);
    problem.teachers().forEach(this::addTeacherClashes);
    problem.studentSets().stream()
        .filter(StudentGroup::isClassGroup)
        .forEach(this::addClassGroupClashes);
    problem.rooms().forEach(this::addRoomClashes);
  }

  CpModel cpModel() {
    return model;
  }

  /** The assumption literal of every included group, in a fixed order. */
  Map<ConflictGroup, BoolVar> literals() {
    return Collections.unmodifiableMap(literals);
  }

  private BoolVar literal(ConflictGroup group) {
    return literals.computeIfAbsent(group, g -> model.newBoolVar(g.toString()));
  }

  /** H4, and H6–H7 for every role of the Lesson. */
  private void addSession(Session session) {
    Lesson lesson = session.lesson();
    Vars v = variables.add(session, start -> true, (role, room) -> true);
    BoolVar[] starts = v.starts().values().toArray(BoolVar[]::new);
    BoolVar isPlaced = model.newBoolVar("placed " + session.id());
    model.addEquality(LinearExpr.sum(starts), isPlaced);
    placed.put(session.id(), isPlaced);
    ConflictGroup load = ConflictGroup.of(Kind.LESSON_LOAD, lesson.id());
    if (included.test(load)) {
      model.addImplication(literal(load), isPlaced);
    }
    for (int role = 0; role < v.rooms().size(); role++) {
      addRole(lesson, load, v.rooms().get(role), lesson.roomTypes().get(role));
    }
  }

  private void addRole(
      Lesson lesson, ConflictGroup load, Map<String, BoolVar> byRoom, String type) {
    BoolVar[] rooms = byRoom.values().toArray(BoolVar[]::new);
    model.addAtMostOne(rooms);
    ConflictGroup requirement = ConflictGroup.of(Kind.ROOM_REQUIREMENT, lesson.id());
    if (!included.test(requirement)) {
      return;
    }
    // Without the requirement the Session needs no Room, so both literals are needed.
    if (included.test(load)) {
      model.addBoolOr(rooms).onlyEnforceIf(new Literal[] {literal(load), literal(requirement)});
    }
    long students =
        lesson.studentSetIds().stream().mapToLong(id -> variables.studentSet(id).size()).sum();
    for (Room room : problem.rooms()) {
      if (!room.type().equals(type) || room.capacity() < students) {
        model.addImplication(literal(requirement), byRoom.get(room.id()).not());
      }
    }
  }

  /** H5. */
  private void addAvailability(Teacher teacher) {
    ConflictGroup group = ConflictGroup.of(Kind.TEACHER_AVAILABILITY, teacher.id());
    if (teacher.unavailable().isEmpty() || !included.test(group)) {
      return;
    }
    BoolVar available = literal(group);
    for (Vars v : variables.taughtBy(teacher)) {
      v.occupancy()
          .forEach((slot, starts) -> {
            if (teacher.unavailable().contains(slot)) {
              starts.forEach(x -> model.addImplication(available, x.not()));
            }
          });
    }
  }

  /**
   * H11 and H12, one group for each. A busy Period counts once, as H1 need not hold here. The
   * redundant counts under the Clashes literal mirror the one of Availability.
   */
  private void addLimits(Teacher teacher) {
    addLimit(teacher, TeacherLimit.Kind.DAYS, Kind.TEACHER_MAX_DAYS);
    addLimit(teacher, TeacherLimit.Kind.PERIODS_PER_DAY, Kind.TEACHER_MAX_PERIODS);
  }

  private void addLimit(Teacher teacher, TeacherLimit.Kind limited, Kind kind) {
    ConflictGroup group = ConflictGroup.of(kind, teacher.id());
    List<Integer> maxima =
        teacher.limits().stream()
            .filter(l -> l.isHard() && l.kind() == limited)
            .map(TeacherLimit::maximum)
            .toList();
    if (maxima.isEmpty() || !included.test(group)) {
      return;
    }
    int maximum = Collections.min(maxima);
    BoolVar within = literal(group);
    List<List<BoolVar>> days =
        variables.occupancyByDay(teacher).stream()
            .map(day -> day.stream().map(variables::anyOf).toList())
            .toList();
    TimeGrid grid = problem.timeGrid();
    long most;
    if (limited == TeacherLimit.Kind.DAYS) {
      BoolVar[] busy =
          days.stream()
              .filter(periods -> !periods.isEmpty())
              .map(variables::anyOf)
              .toArray(BoolVar[]::new);
      model.addLessOrEqual(LinearExpr.sum(busy), maximum).onlyEnforceIf(within);
      most = (long) maximum * grid.periodCount();
    } else {
      days.forEach(periods ->
          model.addLessOrEqual(SessionVariables.sum(periods), maximum).onlyEnforceIf(within));
      most = (long) maximum * grid.dayCount();
    }
    ConflictGroup clashes = ConflictGroup.of(Kind.TEACHER_CLASHES, teacher.id());
    if (included.test(clashes)) {
      atMostPeriods(variables.taughtBy(teacher), most, within, literal(clashes));
    }
  }

  /** H8. */
  private void addPin(Pin pin) {
    ConflictGroup group = ConflictGroup.pin(pin.session());
    if (!included.test(group)) {
      return;
    }
    BoolVar pinned = literal(group);
    Vars v = variables.all().get(pin.session());
    BoolVar start = v.starts().get(pin.start());
    // A start where the Session does not fit has no variable (H10), so the Pin cannot hold.
    if (start == null) {
      model.addBoolOr(new Literal[] {pinned.not()});
    } else {
      model.addImplication(pinned, start);
    }
    for (int role = 0; role < pin.roomIds().size(); role++) {
      int pinnedRole = role;
      pin.roomIds()
          .get(role)
          .ifPresent(room -> model.addImplication(pinned, v.rooms().get(pinnedRole).get(room)));
    }
  }

  /** H9. */
  private void addBlock(SimultaneousBlock block) {
    ConflictGroup group = ConflictGroup.of(Kind.BLOCK, block.id());
    if (!included.test(group)) {
      return;
    }
    BoolVar together = literal(group);
    variables.addEqualStarts(block).forEach(c -> c.onlyEnforceIf(together));
  }

  /** H13. */
  private void addSpreadRule(SpreadRule rule) {
    ConflictGroup group = ConflictGroup.of(Kind.SPREAD_RULE, rule.id());
    if (!included.test(group)) {
      return;
    }
    BoolVar bounded = literal(group);
    variables.addSpreadBounds(rule).forEach(c -> c.onlyEnforceIf(bounded));
  }

  /** H1, plus the counts of Periods a Teacher can teach, in the grid and when available. */
  private void addTeacherClashes(Teacher teacher) {
    ConflictGroup group = ConflictGroup.of(Kind.TEACHER_CLASHES, teacher.id());
    if (!included.test(group)) {
      return;
    }
    BoolVar apart = literal(group);
    List<Vars> taught = variables.taughtBy(teacher);
    atMostOnePerSlot(apart, SessionVariables.occupancyBySlot(taught));
    atMostPeriods(taught, slots(), apart);
    ConflictGroup availability = ConflictGroup.of(Kind.TEACHER_AVAILABILITY, teacher.id());
    if (!teacher.unavailable().isEmpty() && included.test(availability)) {
      // Redundant under both literals: H5 leaves only the available Slots and H1 fills each once.
      atMostPeriods(taught, slots() - teacher.unavailable().size(), apart, literal(availability));
    }
  }

  /** H2, plus the count of Periods a cohort can attend. */
  private void addClassGroupClashes(StudentGroup group) {
    ConflictGroup clashes = ConflictGroup.of(Kind.CLASS_GROUP_CLASHES, group.id());
    if (!included.test(clashes)) {
      return;
    }
    BoolVar apart = literal(clashes);
    variables.cohortResources(group).stream()
        .distinct()
        .forEach(cohort -> {
          atMostOnePerSlot(apart, SessionVariables.occupancyBySlot(cohort));
          atMostPeriods(cohort, slots(), apart);
        });
  }

  // Redundant: Sessions that may not clash occupy distinct Slots, so their placed Periods cannot
  // exceed the grid. It removes no solution, and lets propagation refute an overload.
  private void atMostPeriods(List<Vars> resource, long bound, Literal... enforced) {
    LinearExprBuilder periods = LinearExpr.newBuilder();
    resource.forEach(v -> periods.addTerm(placed.get(v.session().id()), v.session().length()));
    model.addLessOrEqual(periods, bound).onlyEnforceIf(enforced);
  }

  private long slots() {
    TimeGrid grid = problem.timeGrid();
    return (long) grid.dayCount() * grid.periodCount();
  }

  /** H3, plus the count of Periods a Room can hold, which the clashes alone imply. */
  private void addRoomClashes(Room room) {
    ConflictGroup group = ConflictGroup.of(Kind.ROOM_CLASHES, room.id());
    if (!included.test(group)) {
      return;
    }
    BoolVar apart = literal(group);
    atMostOnePerSlot(apart, variables.roomOccupancyBySlot(room));
    // Redundant, but it lets propagation see a Room demand above its Slots. No z is forced on an
    // unplaced Session, so it removes no solution.
    LinearExprBuilder held = LinearExpr.newBuilder();
    for (Vars v : variables.all().values()) {
      for (Map<String, BoolVar> role : v.rooms()) {
        BoolVar z = role.get(room.id());
        if (z != null) {
          held.addTerm(z, v.session().length());
        }
      }
    }
    model.addLessOrEqual(held, slots()).onlyEnforceIf(apart);
  }

  // AtMostOne takes no enforcement literal, so the sum is stated as a linear constraint.
  private void atMostOnePerSlot(BoolVar enforced, Map<Slot, List<BoolVar>> bySlot) {
    bySlot.values().stream()
        .filter(occupants -> occupants.size() > 1)
        .forEach(occupants ->
            model.addLessOrEqual(SessionVariables.sum(occupants), 1).onlyEnforceIf(enforced));
  }
}
