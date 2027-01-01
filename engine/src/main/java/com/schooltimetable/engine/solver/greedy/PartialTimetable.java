package com.schooltimetable.engine.solver.greedy;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The Assignments placed so far, with the occupancy needed to check them and price the next one.
 */
final class PartialTimetable {

  private record Placed(Session session, Assignment assignment) {}

  /**
   * What keeps a Session away from a start: the placed Sessions of which all, or at least one, must
   * leave. With none, nothing that can leave makes room.
   */
  record Blockers(boolean all, List<Session> sessions) {
    private static final Blockers NEVER = new Blockers(false, List.of());
  }

  /**
   * How counting a Session changes the spread rules of its Lesson.
   *
   * @param cost of the weighted deviation of the soft ones
   * @param shortfall of the Sessions missing to reach the minimums of the hard ones
   */
  private record SpreadChange(long cost, int shortfall) {}

  /** One limit of a hard spread rule. */
  record RuleLimit(SpreadRule rule, SpreadRule.Limit limit) {}

  private final Problem problem;
  private final TimeGrid grid;
  private final Map<SessionId, Placed> placed = new LinkedHashMap<>();
  private final Map<Slot, List<Placed>> occupants = new HashMap<>();
  private final Map<String, int[][]> teacherBusy = new HashMap<>();
  private final Map<String, int[][]> classGroupBusy = new HashMap<>();
  private final Map<String, int[]> lessonDays = new HashMap<>();
  private final Map<SessionId, Assignment> reference = new HashMap<>();
  private final Map<String, List<SpreadRule>> spreadRules = new HashMap<>();

  // Asked on every try, so worked out once per Lesson id.
  private final Map<String, Set<String>> clashingLessons = new HashMap<>();
  private final Map<String, Set<String>> lessonClassGroups = new HashMap<>();

  /** Per spread rule, the Sessions starting in the Days of each of its limits. */
  private final Map<String, int[]> spreadCounts = new HashMap<>();

  /**
   * The Sessions missing to reach the minimums of the hard spread rules, kept up to date by {@link
   * #place} and {@link #remove}.
   */
  private int shortfall;

  PartialTimetable(Problem problem) {
    this.problem = problem;
    this.grid = problem.timeGrid();
    problem
        .reference()
        .ifPresent(
            previous -> previous.assignments().forEach(a -> reference.putIfAbsent(a.session(), a)));
    for (SpreadRule rule : problem.spreadRules()) {
      rule.lessonIds()
          .forEach(id -> spreadRules.computeIfAbsent(id, k -> new ArrayList<>()).add(rule));
      if (rule.isHard()) {
        shortfall += rule.limits().stream().mapToInt(SpreadRule.Limit::minimum).sum();
      }
    }
  }

  boolean isPlaced(SessionId id) {
    return placed.containsKey(id);
  }

  int shortfall() {
    return shortfall;
  }

  List<RuleLimit> shortfalls() {
    List<RuleLimit> result = new ArrayList<>();
    for (SpreadRule rule : problem.spreadRules()) {
      for (int i = 0; rule.isHard() && i < rule.limits().size(); i++) {
        if (spreadCounts(rule)[i] < rule.limits().get(i).minimum()) {
          result.add(new RuleLimit(rule, rule.limits().get(i)));
        }
      }
    }
    return result;
  }

  Assignment assignment(SessionId id) {
    return placed.get(id).assignment();
  }

  /**
   * Whether the Session can take this start and these Rooms without breaking H1–H3, H5, H10–H12 or
   * a maximum of H13.
   */
  boolean canPlace(Session session, Slot start, List<String> roomIds) {
    if (!grid.fits(start, session.length()) || exceededSpread(session, start.day()) != null) {
      return false;
    }
    Lesson lesson = session.lesson();
    for (String teacherId : lesson.teacherIds()) {
      if (exceededLimit(teacherId, start, session) != null) {
        return false;
      }
    }
    for (Slot slot : grid.occupied(start, session.length())) {
      if (unavailable(lesson, slot)) {
        return false;
      }
      for (Placed other : occupants.getOrDefault(slot, List.of())) {
        if (clash(lesson, roomIds, other)) {
          return false;
        }
      }
    }
    return true;
  }

  /**
   * Why {@link #canPlace} is false: first the clashes, then one exceeded maximum at a time, so ask
   * again after removing them.
   *
   * @param movable the Sessions that may be removed
   */
  Blockers blockers(Session session, Slot start, List<String> roomIds, Predicate<Session> movable) {
    if (!grid.fits(start, session.length())) {
      return Blockers.NEVER;
    }
    Lesson lesson = session.lesson();
    Set<Session> clashing = new LinkedHashSet<>();
    for (Slot slot : grid.occupied(start, session.length())) {
      if (unavailable(lesson, slot)) {
        return Blockers.NEVER;
      }
      for (Placed other : occupants.getOrDefault(slot, List.of())) {
        if (clash(lesson, roomIds, other)) {
          clashing.add(other.session());
        }
      }
    }
    if (!clashing.isEmpty()) {
      return new Blockers(true, List.copyOf(clashing));
    }
    RuleLimit spread = exceededSpread(session, start.day());
    if (spread != null) {
      return new Blockers(
          false,
          placedSessions(p ->
              spread.rule().lessonIds().contains(p.session().lesson().id())
                  && spread.limit().days().contains(p.assignment().start().day())));
    }
    for (String teacherId : lesson.teacherIds()) {
      TeacherLimit limit = exceededLimit(teacherId, start, session);
      if (limit != null) {
        Predicate<Placed> taught = p -> p.session().lesson().teacherIds().contains(teacherId);
        return switch (limit.kind()) {
          case PERIODS_PER_DAY ->
              new Blockers(
                  false,
                  placedSessions(taught.and(p -> p.assignment().start().day() == start.day())));
          case DAYS ->
              IntStream.range(0, grid.dayCount())
                  .mapToObj(
                      day -> placedSessions(taught.and(p -> p.assignment().start().day() == day)))
                  .filter(day -> !day.isEmpty() && day.stream().allMatch(movable))
                  .min(Comparator.comparingInt(List::size))
                  .map(day -> new Blockers(true, day))
                  .orElse(Blockers.NEVER);
        };
      }
    }
    return Blockers.NEVER;
  }

  private List<Session> placedSessions(Predicate<Placed> filter) {
    return placed.values().stream().filter(filter).map(Placed::session).toList();
  }

  private boolean unavailable(Lesson lesson, Slot slot) {
    for (String teacherId : lesson.teacherIds()) {
      if (problem.teacher(teacherId).orElseThrow().unavailable().contains(slot)) {
        return true;
      }
    }
    return false;
  }

  private boolean clash(Lesson lesson, List<String> roomIds, Placed other) {
    return clashingLessons(lesson).contains(other.session().lesson().id())
        || !Collections.disjoint(roomIds, other.assignment().roomIds());
  }

  /** The limit of a hard spread rule that is already at its maximum on this Day, or null. */
  private RuleLimit exceededSpread(Session session, int day) {
    for (SpreadRule rule : spreadRules.getOrDefault(session.lesson().id(), List.of())) {
      for (int i = 0; rule.isHard() && i < rule.limits().size(); i++) {
        SpreadRule.Limit limit = rule.limits().get(i);
        if (limit.days().contains(day) && spreadCounts(rule)[i] >= limit.maximum()) {
          return new RuleLimit(rule, limit);
        }
      }
    }
    return null;
  }

  /**
   * Counts {@code change} Sessions of the Lesson on the Day in its spread rules. The caller adds
   * the returned shortfall change to {@link #shortfall}.
   */
  private SpreadChange countSpread(Session session, int day, int change) {
    long cost = 0;
    int missing = 0;
    for (SpreadRule rule : spreadRules.getOrDefault(session.lesson().id(), List.of())) {
      int[] counts = spreadCounts(rule);
      for (int i = 0; i < counts.length; i++) {
        SpreadRule.Limit limit = rule.limits().get(i);
        if (limit.days().contains(day)) {
          long before = limit.deviation(counts[i]);
          if (rule.isHard()) {
            missing +=
                Math.max(0, limit.minimum() - counts[i] - change)
                    - Math.max(0, limit.minimum() - counts[i]);
          }
          counts[i] += change;
          cost += (limit.deviation(counts[i]) - before) * rule.weight().orElse(0);
        }
      }
    }
    return new SpreadChange(cost, missing);
  }

  /** The H11 or H12 limit the Session would break, the Teacher being free in its Slots (H1). */
  private TeacherLimit exceededLimit(String teacherId, Slot start, Session session) {
    for (TeacherLimit limit : problem.teacher(teacherId).orElseThrow().limits()) {
      if (!limit.isHard()) {
        continue;
      }
      int[][] busy = busy(teacherBusy, teacherId);
      int periods = busyPeriods(busy[start.day()]);
      int value =
          switch (limit.kind()) {
            case DAYS -> busyDays(busy) + (periods == 0 ? 1 : 0);
            case PERIODS_PER_DAY -> periods + session.length();
          };
      if (limit.excess(value) > 0) {
        return limit;
      }
    }
    return null;
  }

  /** S5 and S6 for one Teacher. */
  private long limitCost(Teacher teacher) {
    long cost = 0;
    for (TeacherLimit limit : teacher.limits()) {
      if (limit.isHard()) {
        continue;
      }
      int[][] busy = busy(teacherBusy, teacher.id());
      int excess =
          switch (limit.kind()) {
            case DAYS -> limit.excess(busyDays(busy));
            case PERIODS_PER_DAY ->
                Arrays.stream(busy).mapToInt(day -> limit.excess(busyPeriods(day))).sum();
          };
      cost += Math.multiplyFull(limit.weight().getAsInt(), excess);
    }
    return cost;
  }

  private int[] spreadCounts(SpreadRule rule) {
    return spreadCounts.computeIfAbsent(rule.id(), id -> new int[rule.limits().size()]);
  }

  private static int busyDays(int[][] busy) {
    return (int) Arrays.stream(busy).filter(day -> busyPeriods(day) > 0).count();
  }

  private static int busyPeriods(int[] day) {
    return (int) Arrays.stream(day).filter(sessions -> sessions > 0).count();
  }

  /** The ids of the Lessons that share a Teacher or a Student with this one, itself included. */
  private Set<String> clashingLessons(Lesson lesson) {
    return clashingLessons.computeIfAbsent(
        lesson.id(),
        id ->
            problem.lessons().stream()
                .filter(other -> clash(lesson, other))
                .map(Lesson::id)
                .collect(Collectors.toSet()));
  }

  private boolean clash(Lesson a, Lesson b) {
    return a.teacherIds().stream().anyMatch(b.teacherIds()::contains)
        || a.studentSetIds().stream()
            .anyMatch(set -> b.studentSetIds().stream().anyMatch(o -> problem.overlaps(set, o)));
  }

  /**
   * Places the Session, updating the {@link #shortfall}, and returns the increase of the weighted
   * soft score.
   */
  long place(Session session, Slot start, List<String> roomIds) {
    Assignment assignment = new Assignment(session.id(), start, roomIds);
    Placed added = new Placed(session, assignment);
    placed.put(session.id(), added);
    int day = start.day();
    long spread = lessonDay(session)[day]++ > 0 ? 1 : 0;
    SpreadChange spreadChange = countSpread(session, day, 1);
    shortfall += spreadChange.shortfall();
    long gaps = 0;
    long undesired = 0;
    long limits = 0;
    for (String teacherId : session.lesson().teacherIds()) {
      Teacher teacher = problem.teacher(teacherId).orElseThrow();
      int[] busy = busy(teacherBusy, teacherId)[day];
      gaps -= gaps(busy);
      limits -= limitCost(teacher);
      for (Slot slot : grid.occupied(start, session.length())) {
        busy[slot.period()]++;
        undesired += teacher.undesiredWeight(slot, problem.weights().undesiredSlots());
      }
      gaps += gaps(busy);
      limits += limitCost(teacher);
    }
    for (String groupId : classGroups(session.lesson())) {
      int[] busy = busy(classGroupBusy, groupId)[day];
      gaps -= gaps(busy);
      StudentGroup group = problem.studentSet(groupId).orElseThrow();
      for (Slot slot : grid.occupied(start, session.length())) {
        if (busy[slot.period()]++ == 0) {
          undesired += group.undesiredWeight(slot);
        }
      }
      gaps += gaps(busy);
    }
    for (Slot slot : grid.occupied(start, session.length())) {
      occupants.computeIfAbsent(slot, s -> new ArrayList<>()).add(added);
    }
    return problem.weights().gaps() * gaps
        + problem.weights().spread() * spread
        + spreadChange.cost()
        + undesired
        + limits
        + problem.weights().changes() * (changed(session, assignment) ? 1L : 0L);
  }

  /** Takes the placed Session out, updating the {@link #shortfall}. */
  // The very object put in is the one to take out, and comparing Sessions by value is slow.
  @SuppressWarnings("ReferenceEquality")
  void remove(Session session) {
    Placed removed = placed.remove(session.id());
    Slot start = removed.assignment().start();
    lessonDay(session)[start.day()]--;
    shortfall += countSpread(session, start.day(), -1).shortfall();
    for (Slot slot : grid.occupied(start, session.length())) {
      occupants.get(slot).removeIf(other -> other == removed);
      for (String teacherId : session.lesson().teacherIds()) {
        busy(teacherBusy, teacherId)[slot.day()][slot.period()]--;
      }
      for (String groupId : classGroups(session.lesson())) {
        busy(classGroupBusy, groupId)[slot.day()][slot.period()]--;
      }
    }
  }

  private int[] lessonDay(Session session) {
    return lessonDays.computeIfAbsent(session.lesson().id(), id -> new int[grid.dayCount()]);
  }

  private int[][] busy(Map<String, int[][]> byId, String id) {
    return byId.computeIfAbsent(id, k -> new int[grid.dayCount()][grid.periodCount()]);
  }

  private Set<String> classGroups(Lesson lesson) {
    return lessonClassGroups.computeIfAbsent(
        lesson.id(),
        id -> {
          Set<String> groups = new LinkedHashSet<>();
          for (String setId : lesson.studentSetIds()) {
            StudentGroup set = problem.studentSet(setId).orElseThrow();
            groups.add(set.parentId().orElse(setId));
          }
          return groups;
        });
  }

  private static int gaps(int[] busy) {
    int first = -1;
    int last = -1;
    int count = 0;
    for (int p = 0; p < busy.length; p++) {
      if (busy[p] > 0) {
        first = first < 0 ? p : first;
        last = p;
        count++;
      }
    }
    return count == 0 ? 0 : last - first + 1 - count;
  }

  private boolean changed(Session session, Assignment now) {
    Assignment before = reference.get(session.id());
    if (before == null) {
      return false;
    }
    int referenced = Math.min(session.lesson().roomTypes().size(), before.roomIds().size());
    boolean otherRoom =
        !before.roomIds().subList(0, referenced).equals(now.roomIds().subList(0, referenced));
    return otherRoom || !before.start().equals(now.start());
  }
}
