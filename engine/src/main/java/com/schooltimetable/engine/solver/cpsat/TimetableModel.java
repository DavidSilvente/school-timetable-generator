package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.DecisionStrategyProto.DomainReductionStrategy;
import com.google.ortools.sat.DecisionStrategyProto.VariableSelectionStrategy;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearArgument;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.cpsat.SessionVariables.Vars;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** The CP-SAT model of one Problem, with variables only on pruned domains (H5–H8, H10). */
final class TimetableModel {

  private final Problem problem;
  private final TimeGrid grid;
  private final CpModel model = new CpModel();
  private final SessionVariables variables;
  private final Map<SessionId, Vars> vars;
  private final LinearExprBuilder objective = LinearExpr.newBuilder();
  private final BoolVar never;
  private final boolean countChanges;
  private final LinearExprBuilder changedCount = LinearExpr.newBuilder();

  private final Set<ModelVariant> variants;

  /** The groups of interchangeable Sessions, each by index; only with a symmetry variant. */
  private final List<List<Vars>> interchangeable = new ArrayList<>();

  /**
   * @param warmStart the solution hint when the Problem has no Reference timetable (the Reference
   *     is always the hint when present)
   * @param countChanges whether the changed Sessions are counted even when their weight is 0, as
   *     {@link #minimizeChangesFirst()} needs
   */
  TimetableModel(Problem problem, Optional<Timetable> warmStart, boolean countChanges) {
    this(problem, warmStart, countChanges, Set.of());
  }

  /** As above, with the formulations of {@code variants}; none in production. */
  TimetableModel(
      Problem problem,
      Optional<Timetable> warmStart,
      boolean countChanges,
      Set<ModelVariant> variants) {
    this.variants = variants;
    this.problem = problem;
    this.countChanges = countChanges;
    this.grid = problem.timeGrid();
    this.never = model.newBoolVar("never");
    model.addEquality(never, 0);
    this.variables = new SessionVariables(problem, model);
    this.vars = variables.all();
    problem.sessions().forEach(this::addSession);
    addClashesByOccupancy();
    // H9
    problem.blocks().forEach(variables::addEqualStarts);
    addGaps();
    addSpread();
    problem.spreadRules().forEach(this::addSpreadRule);
    addUndesiredSlots();
    problem.teachers().forEach(this::addLimits);
    addReference();
    addSymmetryBreaking();
    if (variants.contains(ModelVariant.DAY_STRATEGY)) {
      addDayStrategy();
    }
    problem.reference().or(() -> warmStart).ifPresent(this::addHints);
    model.minimize(objective);
  }

  CpModel cpModel() {
    return model;
  }

  /** The weighted S1–S6 sum as an expression, to read it from a solution. */
  LinearArgument objective() {
    return objective;
  }

  /** The number of changed Sessions; counted only with {@code countChanges} or a weight. */
  LinearArgument changedCount() {
    return changedCount;
  }

  /** Replaces the weighted objective with the number of changed Sessions. */
  void minimizeChangesFirst() {
    model.minimize(changedCount);
  }

  /**
   * Restores the weighted objective, keeping at most {@code changes} changed Sessions and hinting
   * {@code found}.
   */
  void minimizeObjectiveWithin(long changes, Timetable found) {
    model.addLessOrEqual(changedCount, changes);
    hint(found);
    model.minimize(objective);
  }

  /**
   * Keeps every Session but the {@code free} ones at its start in {@code current}, until the next
   * call. Rooms stay free. Only the domains of x change, so a step of the neighbourhood search
   * needs no model of its own.
   */
  void fixStarts(Timetable current, Set<SessionId> free) {
    firstAssignments(Optional.of(current))
        .forEach((id, now) ->
            vars.get(id)
                .starts()
                .forEach((slot, x) -> {
                  boolean kept = !free.contains(id) && slot.equals(now.start());
                  model.getBuilder().getVariablesBuilder(x.getIndex()).setDomain(0, kept ? 1 : 0);
                }));
  }

  /** Replaces the hint with {@code timetable}. */
  void hint(Timetable timetable) {
    model.clearHints();
    addHints(timetable);
  }

  /** Replaces the hint with every variable of the solution that {@code solver} found. */
  void hint(CpSolver solver) {
    model.clearHints();
    var hint = model.getBuilder().getSolutionHintBuilder();
    for (int i = 0; i < solver.response().getSolutionCount(); i++) {
      hint.addVars(i).addValues(solver.response().getSolution(i));
    }
  }

  Timetable timetable(CpSolver solver) {
    return timetable(solver::booleanValue);
  }

  /** The Timetable of a solution, read through the value of each literal. */
  Timetable timetable(Predicate<BoolVar> value) {
    List<Assignment> assignments = new ArrayList<>(vars.size());
    vars.forEach((id, v) ->
        assignments.add(
            new Assignment(
                id,
                chosen(value, v.starts()).orElseThrow(),
                v.rooms().stream().map(role -> chosen(value, role).orElseThrow()).toList())));
    return new Timetable(assignments);
  }

  private static <K> Optional<K> chosen(Predicate<BoolVar> value, Map<K, BoolVar> literals) {
    return literals.entrySet().stream()
        .filter(e -> value.test(e.getValue()))
        .map(Map.Entry::getKey)
        .findFirst();
  }

  // Variables and H4

  private void addSession(Session session) {
    Vars v =
        variables.add(
            session,
            start -> isFeasibleStart(session, start),
            (role, room) -> isEligible(session, role, room));
    // An empty domain makes ExactlyOne unsatisfiable, so the Problem is proved infeasible.
    model.addExactlyOne(v.starts().values().toArray(BoolVar[]::new));
    v.rooms().forEach(role -> model.addExactlyOne(role.values().toArray(BoolVar[]::new)));
  }

  /** H10, H5 and the start of H8. */
  private boolean isFeasibleStart(Session session, Slot start) {
    if (!grid.fits(start, session.length())
        || !problem.pinOf(session.id()).map(pin -> pin.start().equals(start)).orElse(true)) {
      return false;
    }
    List<Slot> occupied = grid.occupied(start, session.length());
    return session.lesson().teacherIds().stream()
        .map(variables::teacher)
        .allMatch(t -> occupied.stream().noneMatch(t.unavailable()::contains));
  }

  /** H6, H7 and the Room of H8, for one role. */
  private boolean isEligible(Session session, int role, Room room) {
    long students =
        session.lesson().studentSetIds().stream()
            .mapToLong(id -> variables.studentSet(id).size())
            .sum();
    Optional<String> pinned =
        problem
            .pinOf(session.id())
            .filter(pin -> role < pin.roomIds().size())
            .flatMap(pin -> pin.roomIds().get(role));
    return session.lesson().roomTypes().get(role).equals(room.type())
        && room.capacity() >= students
        && pinned.map(room.id()::equals).orElse(true);
  }

  // H1–H3

  /** The Sessions of each Teacher and of each cohort: the resources of H1 and H2. */
  private List<List<Vars>> peopleResources() {
    List<List<Vars>> resources = new ArrayList<>();
    for (Teacher teacher : problem.teachers()) {
      resources.add(variables.taughtBy(teacher));
    }
    Set<List<Vars>> cohorts = new LinkedHashSet<>();
    for (StudentGroup group : problem.studentSets()) {
      if (group.isClassGroup()) {
        cohorts.addAll(variables.cohortResources(group));
      }
    }
    resources.addAll(cohorts);
    return resources;
  }

  private void addClashesByOccupancy() {
    for (List<Vars> resource : peopleResources()) {
      SessionVariables.occupancyBySlot(resource)
          .values()
          .forEach(literals -> model.addAtMostOne(literals.toArray(Literal[]::new)));
    }
    for (Room room : problem.rooms()) {
      variables
          .roomOccupancyBySlot(room)
          .values()
          .forEach(literals -> model.addAtMostOne(literals.toArray(Literal[]::new)));
    }
  }

  // S1–S6. Auxiliary variables are defined by equivalence, not bounded from one side, so that the
  // objective equals the Verifier's score also when optimality is not proved.

  private void addGaps() {
    int weight = problem.weights().gaps();
    if (weight == 0) {
      return;
    }
    for (Teacher teacher : problem.teachers()) {
      addGaps(variables.taughtBy(teacher), weight);
    }
    for (StudentGroup group : problem.studentSets()) {
      if (group.isClassGroup()) {
        addGaps(variables.attendedBy(overlapping(group)), weight);
      }
    }
  }

  /** The flag form of formalization §4, S1, for one Teacher or Class group. */
  private void addGaps(List<Vars> sessions, int weight) {
    int n = grid.periodCount();
    for (int day = 0; day < grid.dayCount(); day++) {
      BoolVar[] busy = new BoolVar[n];
      for (int q = 0; q < n; q++) {
        busy[q] = busy(sessions, new Slot(day, q));
      }
      BoolVar[] after = new BoolVar[n];
      after[n - 1] = never;
      for (int q = n - 2; q >= 0; q--) {
        after[q] = or(after[q + 1], busy[q + 1]);
      }
      BoolVar before = never;
      for (int q = 1; q < n - 1; q++) {
        before = or(before, busy[q - 1]);
        BoolVar idle = model.newBoolVar("idle");
        model.addBoolAnd(new Literal[] {busy[q].not(), before, after[q]}).onlyEnforceIf(idle);
        model.addBoolOr(new Literal[] {idle, busy[q], before.not(), after[q].not()});
        objective.addTerm(idle, weight);
      }
    }
  }

  /** Whether any of the Sessions occupies the Slot: Subgroups may be taught at the same time. */
  private BoolVar busy(List<Vars> sessions, Slot slot) {
    List<LinearArgument> occupancies =
        sessions.stream()
            .map(v -> v.occupancy().get(slot))
            .filter(literals -> literals != null)
            .<LinearArgument>map(SessionVariables::sum)
            .toList();
    if (occupancies.isEmpty()) {
      return never;
    }
    BoolVar busy = model.newBoolVar("busy " + slot);
    model.addMaxEquality(busy, occupancies.toArray(LinearArgument[]::new));
    return busy;
  }

  private BoolVar or(BoolVar first, BoolVar second) {
    BoolVar result = model.newBoolVar("or");
    model.addMaxEquality(result, new LinearArgument[] {first, second});
    return result;
  }

  private void addSpread() {
    int weight = problem.weights().spread();
    if (weight == 0) {
      return;
    }
    for (Lesson lesson : problem.lessons()) {
      int sessions = lesson.sessionLengths().size();
      if (sessions < 2) {
        continue;
      }
      for (int day = 0; day < grid.dayCount(); day++) {
        LinearExprBuilder surplus = LinearExpr.newBuilder().add(-1);
        for (Session session : lesson.sessions()) {
          for (Map.Entry<Slot, BoolVar> start : vars.get(session.id()).starts().entrySet()) {
            if (start.getKey().day() == day) {
              surplus.add(start.getValue());
            }
          }
        }
        IntVar excess = model.newIntVar(0, sessions - 1L, "excess " + lesson.id() + " " + day);
        model.addMaxEquality(excess, new LinearArgument[] {surplus, LinearExpr.constant(0)});
        objective.addTerm(excess, weight);
      }
    }
  }

  /** H13 for a hard rule, else the S2 cost of its deviation. */
  private void addSpreadRule(SpreadRule rule) {
    if (rule.isHard()) {
      variables.addSpreadBounds(rule);
      return;
    }
    for (SpreadRule.Limit limit : rule.limits()) {
      BoolVar[] starts = variables.startsOn(rule.lessonIds(), limit.days()).toArray(BoolVar[]::new);
      if (limit.minimum() > 0) {
        addDeviation(
            LinearExpr.newBuilder().addWeightedSum(starts, negated(starts.length)),
            limit.minimum(),
            limit.minimum(),
            rule);
      }
      if (starts.length > limit.maximum()) {
        addDeviation(LinearExpr.newBuilder().addSum(starts), -limit.maximum(), starts.length, rule);
      }
    }
  }

  /** Adds the weight of the rule times max(0, count + offset) to the objective. */
  private void addDeviation(LinearExprBuilder count, long offset, long bound, SpreadRule rule) {
    IntVar deviation = model.newIntVar(0, bound, "deviation " + rule.id());
    model.addMaxEquality(
        deviation, new LinearArgument[] {count.add(offset), LinearExpr.constant(0)});
    objective.addTerm(deviation, rule.weight().getAsInt());
  }

  private static long[] negated(int length) {
    long[] coefficients = new long[length];
    Arrays.fill(coefficients, -1);
    return coefficients;
  }

  private void addUndesiredSlots() {
    int global = problem.weights().undesiredSlots();
    for (Teacher teacher : problem.teachers()) {
      for (Vars v : variables.taughtBy(teacher)) {
        v.occupancy()
            .forEach((slot, literals) -> {
              long weight = teacher.undesiredWeight(slot, global);
              if (weight > 0) {
                literals.forEach(x -> objective.addTerm(x, weight));
              }
            });
      }
    }
    for (StudentGroup group : problem.studentSets()) {
      if (!group.undesiredSets().isEmpty()) {
        addUndesiredSets(group);
      }
    }
  }

  /** A Class group pays once per occupied Slot, however many of its Subgroups are in it. */
  private void addUndesiredSets(StudentGroup group) {
    List<Vars> sessions = variables.attendedBy(overlapping(group));
    for (int day = 0; day < grid.dayCount(); day++) {
      for (int period = 0; period < grid.periodCount(); period++) {
        Slot slot = new Slot(day, period);
        long weight = group.undesiredWeight(slot);
        if (weight > 0) {
          objective.addTerm(busy(sessions, slot), weight);
        }
      }
    }
  }

  /** The ids of every Student set sharing a cohort with the Class group. */
  private Set<String> overlapping(StudentGroup group) {
    Set<String> overlapping = new TreeSet<>();
    variables.cohorts(group).forEach(overlapping::addAll);
    return overlapping;
  }

  /**
   * H11, H12, S5 and S6. H1 is an AtMostOne here, so the occupancy literals of a Day add up to its
   * busy Periods.
   */
  private void addLimits(Teacher teacher) {
    if (teacher.limits().isEmpty()) {
      return;
    }
    List<LinearExpr> periods = new ArrayList<>();
    List<BoolVar> days = new ArrayList<>();
    for (List<List<BoolVar>> day : variables.occupancyByDay(teacher)) {
      List<BoolVar> literals = day.stream().flatMap(List::stream).toList();
      periods.add(SessionVariables.sum(literals));
      days.add(literals.isEmpty() ? never : variables.anyOf(literals));
    }
    for (TeacherLimit limit : teacher.limits()) {
      switch (limit.kind()) {
        case DAYS -> addMaximum(limit, SessionVariables.sum(days), days.size());
        case PERIODS_PER_DAY ->
            periods.forEach(load -> addMaximum(limit, load, grid.periodCount()));
      }
    }
  }

  private void addMaximum(TeacherLimit limit, LinearExpr value, int most) {
    if (limit.isHard()) {
      model.addLessOrEqual(value, limit.maximum());
      return;
    }
    IntVar excess = model.newIntVar(0, most, "excess of " + limit);
    model.addMaxEquality(
        excess,
        new LinearArgument[] {
          LinearExpr.newBuilder().add(value).add(-limit.maximum()), LinearExpr.constant(0)
        });
    objective.addTerm(excess, limit.weight().getAsInt());
  }

  /** The S4 term: changes against the Reference timetable. */
  private void addReference() {
    firstAssignments(problem.reference())
        .forEach((id, before) -> {
          Vars v = vars.get(id);
          if (v != null) {
            addChange(v, before);
          }
        });
  }

  // Symmetry breaking (variants)

  private void addSymmetryBreaking() {
    boolean bySlot = variants.contains(ModelVariant.SYMMETRY_SLOTS);
    if (!bySlot && !variants.contains(ModelVariant.SYMMETRY_DAYS)) {
      return;
    }
    interchangeable.addAll(interchangeableSessions());
    for (List<Vars> group : interchangeable) {
      if (bySlot) {
        // Strictly: they share the Lesson's Teachers, so H1 keeps their starts apart.
        order(
            group,
            slot -> slot.day() * grid.periodCount() + slot.period(),
            grid.dayCount() * grid.periodCount(),
            1);
      } else {
        order(group, Slot::day, grid.dayCount(), 0);
      }
    }
  }

  /**
   * Sessions of one Lesson and length that can trade their whole Assignments without changing
   * feasibility or the objective: they have the same domains, and every constraint and term reads
   * them together, except those that name one Session. So a Session with a Pin (H8) is left out,
   * and one with a Reference Assignment too when the changes (S4) are counted.
   */
  private List<List<Vars>> interchangeableSessions() {
    Set<SessionId> compared =
        problem.weights().changes() != 0 || countChanges
            ? firstAssignments(problem.reference()).keySet()
            : Set.of();
    List<List<Vars>> groups = new ArrayList<>();
    for (Lesson lesson : problem.lessons()) {
      Map<Integer, List<Vars>> byLength = new TreeMap<>();
      for (Session session : lesson.sessions()) {
        if (problem.pinOf(session.id()).isEmpty() && !compared.contains(session.id())) {
          byLength
              .computeIfAbsent(session.length(), length -> new ArrayList<>())
              .add(vars.get(session.id()));
        }
      }
      byLength.values().stream().filter(group -> group.size() > 1).forEach(groups::add);
    }
    return groups;
  }

  /**
   * Each Session of {@code group} is at a position at least {@code gap} after the one before it.
   * With a ladder of "starts at this position or earlier" literals per Session, every step is a
   * clause, later[t] =&gt; earlier[t - gap], which propagates both bounds at once; one comparison
   * of the two start positions as linear sums would propagate much less.
   */
  private void order(List<Vars> group, ToIntFunction<Slot> position, int positions, int gap) {
    BoolVar[] earlier = startedBy(group.get(0), position, positions);
    for (Vars next : group.subList(1, group.size())) {
      BoolVar[] later = startedBy(next, position, positions);
      for (int t = 0; t < positions; t++) {
        if (later[t] != never) {
          model.addImplication(later[t], t < gap ? never : earlier[t - gap]);
        }
      }
      earlier = later;
    }
  }

  /** Per position, whether the Session starts at it or earlier. */
  private BoolVar[] startedBy(Vars v, ToIntFunction<Slot> position, int positions) {
    List<List<BoolVar>> starts = new ArrayList<>();
    for (int t = 0; t < positions; t++) {
      starts.add(new ArrayList<>());
    }
    v.starts().forEach((slot, x) -> starts.get(position.applyAsInt(slot)).add(x));
    BoolVar[] started = new BoolVar[positions];
    BoolVar before = never;
    for (int t = 0; t < positions; t++) {
      if (!starts.get(t).isEmpty()) {
        BoolVar now = model.newBoolVar("started " + v.session().id() + " " + t);
        model.addEquality(
            LinearExpr.newBuilder().add(before).add(SessionVariables.sum(starts.get(t))), now);
        before = now;
      }
      started[t] = before;
    }
    return started;
  }

  /**
   * The hinted Assignments of each group of interchangeable Sessions, handed out again in the order
   * of their starts, so that the hint satisfies the symmetry breaking.
   */
  private Map<SessionId, Assignment> inSymmetryOrder(Map<SessionId, Assignment> hinted) {
    for (List<Vars> group : interchangeable) {
      List<Assignment> found =
          group.stream()
              .map(v -> hinted.remove(v.session().id()))
              .filter(Objects::nonNull)
              .sorted(Comparator.comparing(Assignment::start))
              .toList();
      for (int i = 0; i < found.size(); i++) {
        SessionId id = group.get(i).session().id();
        hinted.put(id, new Assignment(id, found.get(i).start(), found.get(i).roomIds()));
      }
    }
    return hinted;
  }

  // Day level (variants)

  /**
   * Branches first on the starts of the Lessons under a soft spread rule, one Day after another,
   * and takes each: the Lessons with most Sessions first, and every other Day before the rest, as
   * the rules on pairs of consecutive Days and on alternate Days ask. Of the parallel workers, only
   * the one with a fixed search follows it. The branching is on x and not on a count per Day, which
   * presolve would remove and with it the strategy.
   */
  private void addDayStrategy() {
    Set<String> ruled =
        problem.spreadRules().stream()
            .filter(rule -> !rule.isHard())
            .flatMap(rule -> rule.lessonIds().stream())
            .collect(Collectors.toSet());
    List<Integer> days =
        IntStream.range(0, grid.dayCount())
            .boxed()
            .sorted(Comparator.comparingInt(day -> day % 2))
            .toList();
    List<BoolVar> starts =
        problem.lessons().stream()
            .filter(lesson -> ruled.contains(lesson.id()))
            .sorted(Comparator.comparingInt((Lesson l) -> l.sessionLengths().size()).reversed())
            .flatMap(lesson ->
                days.stream()
                    .flatMap(day -> variables.startsOn(List.of(lesson.id()), Set.of(day)).stream()))
            .toList();
    if (!starts.isEmpty()) {
      model.addDecisionStrategy(
          starts.toArray(BoolVar[]::new),
          VariableSelectionStrategy.CHOOSE_FIRST,
          DomainReductionStrategy.SELECT_MAX_VALUE);
    }
  }

  /**
   * Completes the hint on x and z into one on every variable, which auxiliary variables at day and
   * count level follow from: one worker solves the model with the hinted ones fixed. A hint that
   * breaks a hard constraint, or takes too long to complete, stays as it is.
   */
  private void completeHint() {
    CpSolver solver = new CpSolver();
    solver
        .getParameters()
        .setFixVariablesToTheirHintedValue(true)
        .setStopAfterFirstSolution(true)
        .setNumWorkers(1)
        .setMaxTimeInSeconds(5);
    CpSolverStatus status = solver.solve(model);
    if (status == CpSolverStatus.OPTIMAL || status == CpSolverStatus.FEASIBLE) {
      hint(solver);
    }
  }

  /** Seeds the search with {@code timetable} (formalization §5, warm start). */
  private void addHints(Timetable timetable) {
    inSymmetryOrder(firstAssignments(Optional.of(timetable)))
        .forEach((id, before) -> {
          Vars v = vars.get(id);
          if (v == null) {
            return;
          }
          v.starts().forEach((slot, x) -> model.addHint(x, slot.equals(before.start()) ? 1 : 0));
          for (int role = 0; role < Math.min(v.rooms().size(), before.roomIds().size()); role++) {
            String room = before.roomIds().get(role);
            if (v.rooms().get(role).containsKey(room)) {
              v.rooms()
                  .get(role)
                  .forEach((other, z) -> model.addHint(z, other.equals(room) ? 1 : 0));
            }
          }
        });
    if (variants.contains(ModelVariant.DAY_HINT)) {
      completeHint();
    }
  }

  /** The first Assignment of each Session, as the Verifier reads a Timetable (S5.1). */
  private static Map<SessionId, Assignment> firstAssignments(Optional<Timetable> timetable) {
    Map<SessionId, Assignment> first = new LinkedHashMap<>();
    timetable.ifPresent(t -> t.assignments().forEach(a -> first.putIfAbsent(a.session(), a)));
    return first;
  }

  private void addChange(Vars v, Assignment before) {
    int weight = problem.weights().changes();
    if (weight == 0 && !countChanges) {
      return;
    }
    List<BoolVar> kept = new ArrayList<>();
    BoolVar start = v.starts().get(before.start());
    boolean possible = start != null;
    if (possible) {
      kept.add(start);
    }
    for (int role = 0; role < Math.min(v.rooms().size(), before.roomIds().size()); role++) {
      BoolVar room = v.rooms().get(role).get(before.roomIds().get(role));
      possible &= room != null;
      if (room != null) {
        kept.add(room);
      }
    }
    if (!possible) {
      changedCount.add(1);
      objective.add(weight);
      return;
    }
    BoolVar changed = model.newBoolVar("changed " + v.session().id());
    for (BoolVar literal : kept) {
      model.addImplication(changed.not(), literal);
    }
    Literal[] anyLost = new Literal[kept.size()];
    for (int i = 0; i < anyLost.length; i++) {
      anyLost[i] = kept.get(i).not();
    }
    model.addBoolOr(anyLost).onlyEnforceIf(changed);
    changedCount.add(changed);
    objective.addTerm(changed, weight);
  }
}
