package com.schooltimetable.engine.solver.greedy;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.greedy.GreedySolver.Choice;
import com.schooltimetable.engine.solver.greedy.GreedySolver.Together;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.ObjLongConsumer;
import java.util.stream.IntStream;

/**
 * Lowers the weighted soft score of a complete, feasible timetable. A move takes one group to a
 * start drawn at random; the groups in the way are taken out and placed again at their cheapest
 * start, which covers swaps. A move is undone when it leaves a group unplaced or misses a hard
 * spread minimum (H13), so the timetable stays feasible. Late acceptance decides which of the other
 * moves stay: those no worse than the current score, or than the score of {@link #HISTORY} moves
 * ago. The random draws have a fixed seed, so the same input gives the same timetable.
 *
 * <p>It stops at score 0, or after {@link #STALL_PER_GROUP} moves per group in a row without a new
 * best, so a small instance leaves its time to the search that follows.
 */
final class Improvement {

  /**
   * On SpainSchool (445 groups), 20 ends near 750 from 6367 and 100 near 630 after several times as
   * long. The small and medium benchmark instances take a few tenths of a second with 20, and
   * seconds with 100.
   */
  private static final long STALL_PER_GROUP = 20;

  /** On SpainSchool, longer histories converge more slowly. */
  private static final int HISTORY = 3;

  /**
   * A move that takes out more groups than this is given up. On SpainSchool, 2 or 3 end higher, and
   * 10 is slower with no gain.
   */
  private static final int MAX_EJECTED = 6;

  private final PartialTimetable timetable;
  private final List<Together> groups;
  private final List<List<Slot>> domains;
  private final Function<Session, List<List<String>>> rooms;

  /** The cheapest Rooms and cost of a group at a start, leaving the timetable as it was. */
  private final BiFunction<Together, Slot, Optional<Choice>> tryAt;

  private final BooleanSupplier stopped;
  private final Random random = new Random(0);
  private final Map<SessionId, Integer> groupOf = new HashMap<>();

  /** Pinned Sessions with one possible Room per role: they can never move. */
  private final boolean[] immovable;

  Improvement(
      PartialTimetable timetable,
      List<Together> groups,
      List<List<Slot>> domains,
      Function<Session, List<List<String>>> rooms,
      BiFunction<Together, Slot, Optional<Choice>> tryAt,
      BooleanSupplier stopped) {
    this.timetable = timetable;
    this.groups = groups;
    this.domains = domains;
    this.rooms = rooms;
    this.tryAt = tryAt;
    this.stopped = stopped;
    this.immovable = new boolean[groups.size()];
    for (int g = 0; g < groups.size(); g++) {
      Together group = groups.get(g);
      for (Session session : group.sessions()) {
        groupOf.put(session.id(), g);
      }
      immovable[g] =
          group.fixedStart().isPresent()
              && group.sessions().stream().allMatch(s -> rooms.apply(s).size() == 1);
    }
  }

  /**
   * Moves groups until there is no more to gain or a stop.
   *
   * @param problem of the timetable, for the order of the Sessions in the results
   * @param objective the weighted soft score of the timetable as it is now
   * @param improved told each new best timetable and its score, each lower than the one before
   */
  void run(Problem problem, long objective, ObjLongConsumer<Timetable> improved) {
    int[] movable = IntStream.range(0, groups.size()).filter(g -> !immovable[g]).toArray();
    long[] history = new long[HISTORY];
    Arrays.fill(history, objective);
    long current = objective;
    long best = objective;
    long stall = 0;
    for (long move = 0;
        best > 0 && stall < STALL_PER_GROUP * movable.length && !stopped.getAsBoolean();
        move++, stall++) {
      int g = movable[random.nextInt(movable.length)];
      Slot start = domains.get(g).get(random.nextInt(domains.get(g).size()));
      int oldest = (int) (move % HISTORY);
      // Where the groups that the move takes out were.
      Map<Integer, List<Assignment>> before = new LinkedHashMap<>();
      long delta = -take(g, before);
      Optional<Long> rest = moveTo(g, start, before);
      long candidate = current + delta + rest.orElse(0L);
      if (rest.isPresent() && (candidate <= current || candidate <= history[oldest])) {
        current = candidate;
      } else {
        undo(before);
      }
      history[oldest] = current;
      if (current < best) {
        best = current;
        stall = 0;
        improved.accept(
            new Timetable(
                problem.sessions().stream().map(s -> timetable.assignment(s.id())).toList()),
            best);
      }
    }
  }

  /**
   * Places the group, which is out, at this start, and then the groups it takes out. Returns the
   * change of the soft score from there, or empty if the move cannot be made; either way {@code
   * before} holds every group that was taken out, for {@link #undo}.
   */
  private Optional<Long> moveTo(int g, Slot start, Map<Integer, List<Assignment>> before) {
    long cost = 0;
    Optional<Choice> choice = tryAt.apply(groups.get(g), start);
    if (choice.isEmpty()) {
      Optional<Long> removed = clear(g, start, before);
      if (removed.isEmpty()) {
        return Optional.empty();
      }
      cost -= removed.get();
      choice = tryAt.apply(groups.get(g), start);
      if (choice.isEmpty()) {
        return Optional.empty();
      }
    }
    cost += place(g, choice.get());
    for (int h : before.keySet()) {
      if (h == g) {
        continue;
      }
      Optional<Choice> other = cheapestStart(h);
      if (other.isEmpty()) {
        return Optional.empty();
      }
      cost += place(h, other.get());
    }
    return timetable.shortfall() == 0 ? Optional.of(cost) : Optional.empty();
  }

  /**
   * Takes out the groups that keep the group away from this start. Returns the decrease of the soft
   * score, or empty if one of them cannot leave or they are too many.
   */
  private Optional<Long> clear(int g, Slot start, Map<Integer, List<Assignment>> before) {
    long removed = 0;
    List<Session> sessions = groups.get(g).sessions();
    List<Session> inPlace = new ArrayList<>();
    boolean cleared = true;
    for (int i = 0; cleared && i < sessions.size(); i++) {
      Session session = sessions.get(i);
      List<List<String>> options = rooms.apply(session);
      List<String> roomIds =
          options.stream()
              .filter(option -> timetable.canPlace(session, start, option))
              .findFirst()
              .orElseGet(() -> options.get(random.nextInt(options.size())));
      while (cleared && !timetable.canPlace(session, start, roomIds)) {
        PartialTimetable.Blockers blockers =
            timetable.blockers(session, start, roomIds, s -> canLeave(g, s));
        List<Session> leaving = blockers.sessions();
        if (!blockers.all()) {
          List<Session> able = leaving.stream().filter(s -> canLeave(g, s)).toList();
          leaving = able.isEmpty() ? able : List.of(able.get(random.nextInt(able.size())));
        }
        cleared = !leaving.isEmpty() && leaving.stream().allMatch(s -> canLeave(g, s));
        for (int k = 0; cleared && k < leaving.size(); k++) {
          int h = groupOf.get(leaving.get(k).id());
          if (!before.containsKey(h)) {
            removed += take(h, before);
            // The group itself is in "before" too.
            cleared = before.size() <= MAX_EJECTED + 1;
          }
        }
      }
      if (cleared) {
        timetable.place(session, start, roomIds);
        inPlace.add(session);
      }
    }
    inPlace.forEach(timetable::remove);
    return cleared ? Optional.of(removed) : Optional.empty();
  }

  private boolean canLeave(int g, Session session) {
    int h = groupOf.get(session.id());
    return h != g && !immovable[h];
  }

  /** The cheapest start of the group's domain; ties at random. */
  private Optional<Choice> cheapestStart(int g) {
    Choice best = null;
    int ties = 0;
    for (Slot start : domains.get(g)) {
      Optional<Choice> tried = tryAt.apply(groups.get(g), start);
      if (tried.isEmpty()) {
        continue;
      }
      long cost = tried.get().cost();
      int order = best == null ? -1 : Long.compare(cost, best.cost());
      ties = order < 0 ? 1 : ties + (order == 0 ? 1 : 0);
      if (order < 0 || (order == 0 && random.nextInt(ties) == 0)) {
        best = tried.get();
      }
    }
    return Optional.ofNullable(best);
  }

  private long place(int g, Choice choice) {
    long cost = 0;
    List<Session> sessions = groups.get(g).sessions();
    for (int i = 0; i < sessions.size(); i++) {
      cost += timetable.place(sessions.get(i), choice.start(), choice.rooms().get(i));
    }
    return cost;
  }

  /**
   * Takes the placed group out, noting where it was, and returns what it cost there: what placing
   * it returns after it has been removed.
   */
  private long take(int g, Map<Integer, List<Assignment>> before) {
    List<Session> sessions = groups.get(g).sessions();
    List<Assignment> assignments =
        sessions.stream().map(s -> timetable.assignment(s.id())).toList();
    sessions.forEach(timetable::remove);
    long cost = restore(g, assignments);
    sessions.forEach(timetable::remove);
    before.put(g, assignments);
    return cost;
  }

  private long restore(int g, List<Assignment> assignments) {
    long cost = 0;
    for (int i = 0; i < assignments.size(); i++) {
      Assignment a = assignments.get(i);
      cost += timetable.place(groups.get(g).sessions().get(i), a.start(), a.roomIds());
    }
    return cost;
  }

  /** Puts every group that was taken out back where it was. */
  private void undo(Map<Integer, List<Assignment>> before) {
    for (int g : before.keySet()) {
      groups.get(g).sessions().stream()
          .filter(s -> timetable.isPlaced(s.id()))
          .forEach(timetable::remove);
    }
    before.forEach(this::restore);
  }
}
