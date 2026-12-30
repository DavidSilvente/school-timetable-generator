package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.Constraint;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.LinearExpr;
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
import com.schooltimetable.engine.model.TimeGrid;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * The x and z variables of one Problem in one CpModel, and what the optimization and diagnosis
 * models both read from them: the resources of H1–H3 and the equalities of H9.
 */
final class SessionVariables {

  /**
   * The variables of one Session: x per start, z per Room for each role, and for every Slot the
   * start literals that occupy it (their sum is y).
   */
  record Vars(
      Session session,
      Map<Slot, BoolVar> starts,
      List<Map<String, BoolVar>> rooms,
      Map<Slot, List<BoolVar>> occupancy) {}

  private final Problem problem;
  private final CpModel model;
  private final Map<SessionId, Vars> vars = new LinkedHashMap<>();

  SessionVariables(Problem problem, CpModel model) {
    this.problem = problem;
    this.model = model;
  }

  /** The variables added so far, in the order added. */
  Map<SessionId, Vars> all() {
    return vars;
  }

  /**
   * Adds x for every start where the Session fits (H10) and {@code start} accepts, and z, for every
   * role of the Lesson, for every Room that {@code room} accepts for it. H4 is the caller's.
   */
  Vars add(Session session, Predicate<Slot> start, BiPredicate<Integer, Room> room) {
    TimeGrid grid = problem.timeGrid();
    Map<Slot, BoolVar> starts = new LinkedHashMap<>();
    Map<Slot, List<BoolVar>> occupancy = new TreeMap<>();
    for (int day = 0; day < grid.dayCount(); day++) {
      for (int period = 0; period < grid.periodCount(); period++) {
        Slot slot = new Slot(day, period);
        if (!grid.fits(slot, session.length()) || !start.test(slot)) {
          continue;
        }
        BoolVar x = model.newBoolVar("x " + session.id() + " " + slot);
        starts.put(slot, x);
        for (Slot occupied : grid.occupied(slot, session.length())) {
          occupancy.computeIfAbsent(occupied, s -> new ArrayList<>()).add(x);
        }
      }
    }
    List<Map<String, BoolVar>> rooms = new ArrayList<>();
    for (int role = 0; role < session.lesson().roomTypes().size(); role++) {
      Map<String, BoolVar> eligible = new LinkedHashMap<>();
      for (Room candidate : problem.rooms()) {
        if (room.test(role, candidate)) {
          String name = "z " + session.id() + " " + role + " " + candidate.id();
          eligible.put(candidate.id(), model.newBoolVar(name));
        }
      }
      rooms.add(eligible);
    }
    Vars added = new Vars(session, starts, rooms, occupancy);
    vars.put(session.id(), added);
    return added;
  }

  Teacher teacher(String id) {
    return problem.teacher(id).orElseThrow();
  }

  StudentGroup studentSet(String id) {
    return problem.studentSet(id).orElseThrow();
  }

  List<Vars> taughtBy(Teacher teacher) {
    return vars.values().stream()
        .filter(v -> v.session().lesson().teacherIds().contains(teacher.id()))
        .toList();
  }

  List<Vars> attendedBy(Set<String> studentSetIds) {
    return vars.values().stream()
        .filter(
            v -> v.session().lesson().studentSetIds().stream().anyMatch(studentSetIds::contains))
        .toList();
  }

  /** The Sessions of each cohort of a Class group: the resources of its H2. */
  List<List<Vars>> cohortResources(StudentGroup group) {
    return cohorts(group).stream().map(this::attendedBy).toList();
  }

  /**
   * The cohorts of a Class group (ADR-0003), each as the Student sets that cover it: the group and
   * one Subgroup of every Division.
   */
  List<Set<String>> cohorts(StudentGroup group) {
    Map<String, List<String>> divisions = new TreeMap<>();
    for (StudentGroup set : problem.studentSets()) {
      if (set.parentId().equals(Optional.of(group.id()))) {
        divisions
            .computeIfAbsent(set.division().orElseThrow(), d -> new ArrayList<>())
            .add(set.id());
      }
    }
    List<Set<String>> cohorts = List.of(Set.of(group.id()));
    for (List<String> subgroups : divisions.values()) {
      List<Set<String>> split = new ArrayList<>();
      for (Set<String> cohort : cohorts) {
        for (String subgroup : subgroups) {
          Set<String> extended = new TreeSet<>(cohort);
          extended.add(subgroup);
          split.add(extended);
        }
      }
      cohorts = split;
    }
    return cohorts;
  }

  /** Per Slot, the start literals of the resource's Sessions that occupy it. */
  static Map<Slot, List<BoolVar>> occupancyBySlot(List<Vars> resource) {
    Map<Slot, List<BoolVar>> bySlot = new TreeMap<>();
    for (Vars v : resource) {
      v.occupancy()
          .forEach((slot, literals) ->
              bySlot.computeIfAbsent(slot, s -> new ArrayList<>()).addAll(literals));
    }
    return bySlot;
  }

  /** Per Day of the grid, per Slot the Teacher may occupy, the start literals that occupy it. */
  List<List<List<BoolVar>>> occupancyByDay(Teacher teacher) {
    List<List<List<BoolVar>>> days = new ArrayList<>();
    for (int day = 0; day < problem.timeGrid().dayCount(); day++) {
      days.add(new ArrayList<>());
    }
    occupancyBySlot(taughtBy(teacher))
        .forEach((slot, literals) -> days.get(slot.day()).add(literals));
    return days;
  }

  /** A literal holding exactly when any of {@code literals} does. */
  BoolVar anyOf(List<BoolVar> literals) {
    BoolVar any = model.newBoolVar("any");
    model.addMaxEquality(any, literals.toArray(BoolVar[]::new));
    return any;
  }

  /** Per Slot, one literal per role of a Session that may hold the Room then (the v of H3). */
  Map<Slot, List<BoolVar>> roomOccupancyBySlot(Room room) {
    Map<Slot, List<BoolVar>> bySlot = new TreeMap<>();
    for (Vars v : vars.values()) {
      for (Map<String, BoolVar> role : v.rooms()) {
        BoolVar z = role.get(room.id());
        if (z == null) {
          continue;
        }
        v.occupancy()
            .forEach((slot, literals) -> {
              BoolVar held =
                  model.newBoolVar("v " + v.session().id() + " " + room.id() + " " + slot);
              // v >= y + z - 1
              model.addLessOrEqual(
                  LinearExpr.newBuilder().addSum(literals.toArray(BoolVar[]::new)).add(z),
                  LinearExpr.affine(held, 1, 1));
              bySlot.computeIfAbsent(slot, s -> new ArrayList<>()).add(held);
            });
      }
    }
    return bySlot;
  }

  /** The start literals of the Lessons' Sessions on any of the Days. */
  List<BoolVar> startsOn(List<String> lessonIds, Set<Integer> days) {
    List<BoolVar> starts = new ArrayList<>();
    for (String lessonId : lessonIds) {
      for (Session session : problem.lesson(lessonId).orElseThrow().sessions()) {
        vars.get(session.id())
            .starts()
            .forEach((slot, x) -> {
              if (days.contains(slot.day())) {
                starts.add(x);
              }
            });
      }
    }
    return starts;
  }

  /** H13 for one hard spread rule. */
  List<Constraint> addSpreadBounds(SpreadRule rule) {
    List<Constraint> added = new ArrayList<>();
    for (SpreadRule.Limit limit : rule.limits()) {
      LinearExpr count = sum(startsOn(rule.lessonIds(), limit.days()));
      added.add(model.addGreaterOrEqual(count, limit.minimum()));
      added.add(model.addLessOrEqual(count, limit.maximum()));
    }
    return added;
  }

  /** H9 in the multiset form, over the variables of the block's Sessions. */
  List<Constraint> addEqualStarts(SimultaneousBlock block) {
    List<Constraint> added = new ArrayList<>();
    List<Lesson> lessons =
        block.lessonIds().stream().map(id -> problem.lesson(id).orElseThrow()).toList();
    Lesson first = lessons.get(0);
    for (int length : new TreeSet<>(first.sessionLengths())) {
      Map<Slot, List<BoolVar>> reference = startsOf(first, length);
      for (Lesson other : lessons.subList(1, lessons.size())) {
        Map<Slot, List<BoolVar>> own = startsOf(other, length);
        Set<Slot> slots = new TreeSet<>(reference.keySet());
        slots.addAll(own.keySet());
        for (Slot slot : slots) {
          added.add(
              model.addEquality(
                  sum(reference.getOrDefault(slot, List.of())),
                  sum(own.getOrDefault(slot, List.of()))));
        }
      }
    }
    return added;
  }

  /** Per Slot, the literals of the Lesson's Sessions of {@code length} that start there. */
  private Map<Slot, List<BoolVar>> startsOf(Lesson lesson, int length) {
    Map<Slot, List<BoolVar>> starts = new TreeMap<>();
    for (Session session : lesson.sessions()) {
      if (session.length() == length) {
        vars.get(session.id())
            .starts()
            .forEach((slot, x) -> starts.computeIfAbsent(slot, s -> new ArrayList<>()).add(x));
      }
    }
    return starts;
  }

  static LinearExpr sum(List<BoolVar> literals) {
    return LinearExpr.sum(literals.toArray(BoolVar[]::new));
  }
}
