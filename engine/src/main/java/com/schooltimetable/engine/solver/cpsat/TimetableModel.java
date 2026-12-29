package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.IntervalVar;
import com.google.ortools.sat.LinearArgument;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import com.google.ortools.sat.Literal;
import com.google.ortools.util.Domain;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.cpsat.SessionVariables.Vars;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/** The CP-SAT model of one Problem, with variables only on pruned domains (H5–H8, H10). */
final class TimetableModel {

  private final Problem problem;
  private final TimeGrid grid;
  private final CpModel model = new CpModel();
  private final SessionVariables variables;
  private final Map<SessionId, Vars> vars;
  private final LinearExprBuilder objective = LinearExpr.newBuilder();
  private final BoolVar never;

  TimetableModel(Problem problem, CpSatSolver.Encoding encoding) {
    this.problem = problem;
    this.grid = problem.timeGrid();
    this.never = model.newBoolVar("never");
    model.addEquality(never, 0);
    this.variables = new SessionVariables(problem, model);
    this.vars = variables.all();
    problem.sessions().forEach(this::addSession);
    switch (encoding) {
      case AT_MOST_ONE -> addClashesByOccupancy();
      case NO_OVERLAP -> addClashesByIntervals();
    }
    // H9
    problem.blocks().forEach(variables::addEqualStarts);
    addGaps();
    addSpread();
    addUndesiredSlots();
    addReference();
    model.minimize(objective);
  }

  CpModel cpModel() {
    return model;
  }

  Timetable timetable(CpSolver solver) {
    List<Assignment> assignments = new ArrayList<>(vars.size());
    vars.forEach((id, v) ->
        assignments.add(
            new Assignment(
                id, chosen(solver, v.starts()).orElseThrow(), chosen(solver, v.rooms()))));
    return new Timetable(assignments);
  }

  private static <K> Optional<K> chosen(CpSolver solver, Map<K, BoolVar> literals) {
    return literals.entrySet().stream()
        .filter(e -> solver.booleanValue(e.getValue()))
        .map(Map.Entry::getKey)
        .findFirst();
  }

  // Variables and H4

  private void addSession(Session session) {
    Vars v =
        variables.add(
            session, start -> isFeasibleStart(session, start), room -> isEligible(session, room));
    // An empty domain makes ExactlyOne unsatisfiable, so the Problem is proved infeasible.
    model.addExactlyOne(v.starts().values().toArray(BoolVar[]::new));
    if (session.lesson().roomType().isPresent()) {
      model.addExactlyOne(v.rooms().values().toArray(BoolVar[]::new));
    }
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

  /** H6, H7 and the Room of H8. */
  private boolean isEligible(Session session, Room room) {
    long students =
        session.lesson().studentSetIds().stream()
            .mapToLong(id -> variables.studentSet(id).size())
            .sum();
    return session.lesson().roomType().equals(Optional.of(room.type()))
        && room.capacity() >= students
        && problem.pinOf(session.id()).flatMap(Pin::roomId).map(room.id()::equals).orElse(true);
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

  private void addClashesByIntervals() {
    Map<SessionId, IntVar> startOnAxis = new HashMap<>();
    Map<SessionId, IntervalVar> intervals = new HashMap<>();
    Map<String, List<IntervalVar>> byRoom = new LinkedHashMap<>();
    for (Vars v : vars.values()) {
      // Without a feasible start the model is already infeasible, and an empty domain is invalid.
      if (v.starts().isEmpty()) {
        continue;
      }
      SessionId id = v.session().id();
      long[] positions = v.starts().keySet().stream().mapToLong(this::position).toArray();
      IntVar start = model.newIntVarFromDomain(Domain.fromValues(positions), "start " + id);
      LinearExprBuilder selected = LinearExpr.newBuilder();
      v.starts().forEach((slot, x) -> selected.addTerm(x, position(slot)));
      model.addEquality(start, selected);
      startOnAxis.put(id, start);
      intervals.put(
          id, model.newFixedSizeIntervalVar(start, v.session().length(), "interval " + id));
    }
    for (List<Vars> resource : peopleResources()) {
      addNoOverlap(
          resource.stream()
              .map(v -> intervals.get(v.session().id()))
              .filter(interval -> interval != null)
              .toList());
    }
    for (Vars v : vars.values()) {
      IntVar start = startOnAxis.get(v.session().id());
      if (start == null) {
        continue;
      }
      v.rooms()
          .forEach((roomId, z) ->
              byRoom
                  .computeIfAbsent(roomId, r -> new ArrayList<>())
                  .add(
                      model.newOptionalFixedSizeIntervalVar(
                          start,
                          v.session().length(),
                          z,
                          "interval " + v.session().id() + " " + roomId)));
    }
    byRoom.values().forEach(this::addNoOverlap);
  }

  private void addNoOverlap(List<IntervalVar> intervals) {
    if (intervals.size() > 1) {
      model.addNoOverlap(intervals.toArray(IntervalVar[]::new));
    }
  }

  private long position(Slot slot) {
    return (long) slot.day() * grid.periodCount() + slot.period();
  }

  // S1–S4. Auxiliary variables are defined by equivalence, not bounded from one side, so that the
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
        Set<String> overlapping = new TreeSet<>();
        variables.cohorts(group).forEach(overlapping::addAll);
        addGaps(variables.attendedBy(overlapping), weight);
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

  private void addUndesiredSlots() {
    int weight = problem.weights().undesiredSlots();
    if (weight == 0) {
      return;
    }
    for (Teacher teacher : problem.teachers()) {
      for (Vars v : variables.taughtBy(teacher)) {
        v.occupancy()
            .forEach((slot, literals) -> {
              if (teacher.undesired().contains(slot)) {
                literals.forEach(x -> objective.addTerm(x, weight));
              }
            });
      }
    }
  }

  /** The Reference timetable as solution hint and as the S4 term. */
  private void addReference() {
    Map<SessionId, Assignment> previous = new LinkedHashMap<>();
    problem
        .reference()
        .ifPresent(reference ->
            reference.assignments().forEach(a -> previous.putIfAbsent(a.session(), a)));
    previous.forEach((id, before) -> {
      Vars v = vars.get(id);
      if (v != null) {
        v.starts().forEach((slot, x) -> model.addHint(x, slot.equals(before.start()) ? 1 : 0));
        before
            .roomId()
            .filter(v.rooms()::containsKey)
            .ifPresent(room ->
                v.rooms().forEach((other, z) -> model.addHint(z, other.equals(room) ? 1 : 0)));
        addChange(v, before);
      }
    });
  }

  private void addChange(Vars v, Assignment before) {
    int weight = problem.weights().changes();
    if (weight == 0) {
      return;
    }
    List<BoolVar> kept = new ArrayList<>();
    BoolVar start = v.starts().get(before.start());
    boolean possible = start != null;
    if (possible) {
      kept.add(start);
    }
    if (v.session().lesson().roomType().isPresent() && before.roomId().isPresent()) {
      BoolVar room = v.rooms().get(before.roomId().get());
      possible &= room != null;
      if (room != null) {
        kept.add(room);
      }
    }
    if (!possible) {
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
    objective.addTerm(changed, weight);
  }
}
