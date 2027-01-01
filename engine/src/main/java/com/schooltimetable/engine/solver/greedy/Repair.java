package com.schooltimetable.engine.solver.greedy;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.solver.greedy.GreedySolver.Together;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Iterative forward search: places the missing groups one at a time, removing the groups in the
 * way, until every group is placed and no hard spread minimum (H13) is missed. A removal costs more
 * each time the same group at the same start has caused it (conflict-based statistics), which keeps
 * the search out of cycles. The random tie-breaks have a fixed seed, so the same input gives the
 * same timetable.
 *
 * <p>It gives up after {@link #STALL_PER_GROUP} moves per group in a row without fewer unplaced
 * groups plus missed minimums than ever before, so an instance without a timetable does not use the
 * whole time limit.
 */
final class Repair {

  /** SpainSchool (445 groups) stalls for 9 moves at most. */
  private static final long STALL_PER_GROUP = 100;

  /**
   * Above the price of any removals, so a start that misses a hard minimum never ties with them.
   */
  private static final long SHORTFALL_PRICE = 1L << 32;

  private record Removal(int by, Slot start, int removed) {}

  /**
   * A start for a group, its Rooms and the groups that must leave.
   *
   * @param price of the removals and the missed minimums
   * @param softCost the increase of the weighted soft score of the group's Sessions
   */
  private record Move(
      Slot start, List<List<String>> rooms, List<Integer> removed, long price, long softCost) {}

  private static final Comparator<Move> CHEAPEST =
      Comparator.comparingLong(Move::price).thenComparingLong(Move::softCost);

  private final PartialTimetable timetable;
  private final List<Together> groups;
  private final List<List<Slot>> domains;
  private final Function<Session, List<List<String>>> rooms;
  private final BooleanSupplier stopped;
  private final Random random = new Random(0);
  private final Map<SessionId, Integer> groupOf = new HashMap<>();
  private final Map<Removal, Integer> removals = new HashMap<>();
  private final int[] timesRemoved;

  /** Pinned Sessions with one possible Room per role: placed, they can never move. */
  private final boolean[] immovable;

  /** The starts a group is restricted to, while it is moved towards a missed minimum. */
  private final Map<Integer, List<Slot>> required = new HashMap<>();

  Repair(
      PartialTimetable timetable,
      List<Together> groups,
      List<List<Slot>> domains,
      Function<Session, List<List<String>>> rooms,
      BooleanSupplier stopped) {
    this.timetable = timetable;
    this.groups = groups;
    this.domains = domains;
    this.rooms = rooms;
    this.stopped = stopped;
    this.timesRemoved = new int[groups.size()];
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
   * Returns true once the timetable is complete and feasible, false when stopped, when it gives up
   * or when no timetable is possible.
   */
  boolean run() {
    if (domains.stream().anyMatch(List::isEmpty)) {
      return false;
    }
    long fewest = Long.MAX_VALUE;
    long stall = 0;
    while (!stopped.getAsBoolean()) {
      long missing = missing();
      if (missing < fewest) {
        fewest = missing;
        stall = 0;
      } else if (++stall > STALL_PER_GROUP * groups.size()) {
        return false;
      }
      Optional<Integer> next = nextUnplaced();
      if (next.isEmpty()) {
        if (timetable.shortfall() == 0) {
          return true;
        }
        if (!removeTowardsMinimum()) {
          return false;
        }
        continue;
      }
      int g = next.get();
      List<Slot> starts = required.remove(g);
      Move best = bestMove(g, starts == null ? domains.get(g) : starts);
      if (best != null) {
        apply(g, best);
      } else if (starts == null) {
        // Only what can never move is in the way.
        return false;
      }
    }
    return false;
  }

  /** The unplaced groups plus the Sessions missing to reach the hard spread minimums. */
  private long missing() {
    return IntStream.range(0, groups.size()).filter(g -> !isPlaced(g)).count()
        + timetable.shortfall();
  }

  private boolean isPlaced(int g) {
    return timetable.isPlaced(groups.get(g).sessions().getFirst().id());
  }

  /** Immovable groups first, then those with few starts that have been removed often. */
  private Optional<Integer> nextUnplaced() {
    Comparator<Integer> order =
        Comparator.<Integer, Boolean>comparing(g -> !immovable[g])
            .thenComparingDouble(g -> domains.get(g).size() / (1.0 + timesRemoved[g]));
    Integer next = null;
    for (int g = 0; g < groups.size(); g++) {
      if (!isPlaced(g) && (next == null || order.compare(g, next) < 0)) {
        next = g;
      }
    }
    return Optional.ofNullable(next);
  }

  /** The cheapest start by removals and missed minimums, then by soft score; ties at random. */
  private Move bestMove(int g, List<Slot> starts) {
    Move best = null;
    int ties = 0;
    for (Slot start : starts) {
      if (stopped.getAsBoolean()) {
        return best;
      }
      Optional<Move> tried = tryMove(g, start);
      if (tried.isEmpty()) {
        continue;
      }
      Move move = tried.get();
      int order = best == null ? -1 : CHEAPEST.compare(move, best);
      ties = order < 0 ? 1 : ties + (order == 0 ? 1 : 0);
      if (order < 0 || (order == 0 && random.nextInt(ties) == 0)) {
        best = move;
      }
    }
    return best;
  }

  /**
   * The move of the group to this start, or empty if a Session cannot go there. It is tried on the
   * timetable itself and undone, so the same Assignments stay placed. Those that were removed on
   * the way are placed again, which puts them last in the order that later tries follow.
   */
  private Optional<Move> tryMove(int g, Slot start) {
    List<Session> sessions = groups.get(g).sessions();
    Map<Integer, List<Assignment>> removed = new LinkedHashMap<>();
    List<List<String>> chosen = new ArrayList<>();
    long softCost = 0;
    for (Session session : sessions) {
      Optional<List<String>> roomIds = cheapestRooms(g, session, start);
      if (roomIds.isEmpty()) {
        break;
      }
      clear(g, session, start, roomIds.get(), removed);
      softCost += timetable.place(session, start, roomIds.get());
      chosen.add(roomIds.get());
    }
    // Priced before the undo: the shortfall is that of the timetable with the group at this start.
    long price = price(g, start, removed) + SHORTFALL_PRICE * timetable.shortfall();
    sessions.subList(0, chosen.size()).forEach(timetable::remove);
    restore(removed);
    return chosen.size() == sessions.size()
        ? Optional.of(new Move(start, chosen, List.copyOf(removed.keySet()), price, softCost))
        : Optional.empty();
  }

  /**
   * The Rooms for the Session at this start with the fewest removals, then the lowest soft cost;
   * the first of them on a tie. Empty if no choice of Rooms can be cleared. Tried and undone as in
   * {@link #tryMove}.
   */
  private Optional<List<String>> cheapestRooms(int g, Session session, Slot start) {
    List<String> best = null;
    long bestPrice = Long.MAX_VALUE;
    long bestSoftCost = Long.MAX_VALUE;
    for (List<String> option : rooms.apply(session)) {
      Map<Integer, List<Assignment>> removed = new LinkedHashMap<>();
      if (clear(g, session, start, option, removed)) {
        long price = price(g, start, removed);
        long softCost = timetable.place(session, start, option);
        timetable.remove(session);
        if (price < bestPrice || (price == bestPrice && softCost < bestSoftCost)) {
          best = option;
          bestPrice = price;
          bestSoftCost = softCost;
        }
      }
      restore(removed);
    }
    return Optional.ofNullable(best);
  }

  /**
   * Removes the groups that keep the Session away, adding them to {@code removed}; false if one of
   * them cannot leave.
   */
  private boolean clear(
      int g,
      Session session,
      Slot start,
      List<String> roomIds,
      Map<Integer, List<Assignment>> removed) {
    while (!timetable.canPlace(session, start, roomIds)) {
      PartialTimetable.Blockers blockers =
          timetable.blockers(session, start, roomIds, s -> canLeave(g, s));
      List<Session> leaving = blockers.sessions();
      if (!blockers.all()) {
        leaving =
            leaving.stream()
                .filter(s -> canLeave(g, s))
                .min(
                    Comparator.comparingInt((Session s) ->
                            removals.getOrDefault(new Removal(g, start, groupOf.get(s.id())), 0))
                        .thenComparingInt(s -> timesRemoved[groupOf.get(s.id())]))
                .map(List::of)
                .orElse(List.of());
      }
      if (leaving.isEmpty() || !leaving.stream().allMatch(s -> canLeave(g, s))) {
        return false;
      }
      for (Session other : leaving) {
        int h = groupOf.get(other.id());
        if (!removed.containsKey(h)) {
          removed.put(h, remove(h));
        }
      }
    }
    return true;
  }

  private boolean canLeave(int g, Session session) {
    int h = groupOf.get(session.id());
    return h != g && !immovable[h];
  }

  private long price(int g, Slot start, Map<Integer, List<Assignment>> removed) {
    return removed.keySet().stream()
        .mapToLong(h -> 1 + removals.getOrDefault(new Removal(g, start, h), 0))
        .sum();
  }

  private List<Assignment> remove(int g) {
    List<Assignment> assignments = new ArrayList<>();
    for (Session session : groups.get(g).sessions()) {
      assignments.add(timetable.assignment(session.id()));
      timetable.remove(session);
    }
    return assignments;
  }

  private void restore(Map<Integer, List<Assignment>> removed) {
    removed.forEach((g, assignments) -> {
      for (int i = 0; i < assignments.size(); i++) {
        Assignment a = assignments.get(i);
        timetable.place(groups.get(g).sessions().get(i), a.start(), a.roomIds());
      }
    });
  }

  private void apply(int g, Move move) {
    for (int h : move.removed()) {
      remove(h);
      timesRemoved[h]++;
      removals.merge(new Removal(g, move.start(), h), 1, Integer::sum);
    }
    for (int i = 0; i < groups.get(g).sessions().size(); i++) {
      timetable.place(groups.get(g).sessions().get(i), move.start(), move.rooms().get(i));
    }
  }

  /**
   * With every group placed, takes out one that can move into the Days of a missed minimum. False
   * if there is none for any of them.
   */
  private boolean removeTowardsMinimum() {
    List<PartialTimetable.RuleLimit> missed = new ArrayList<>(timetable.shortfalls());
    while (!missed.isEmpty()) {
      PartialTimetable.RuleLimit shortfall = missed.remove(random.nextInt(missed.size()));
      List<Integer> candidates = new ArrayList<>();
      for (int g = 0; g < groups.size(); g++) {
        if (!immovable[g] && canServe(g, shortfall)) {
          candidates.add(g);
        }
      }
      if (!candidates.isEmpty()) {
        int fewest = candidates.stream().mapToInt(g -> timesRemoved[g]).min().orElseThrow();
        candidates.removeIf(g -> timesRemoved[g] > fewest);
        int g = candidates.get(random.nextInt(candidates.size()));
        required.put(g, into(g, shortfall));
        remove(g);
        timesRemoved[g]++;
        return true;
      }
    }
    return false;
  }

  private boolean canServe(int g, PartialTimetable.RuleLimit shortfall) {
    return !into(g, shortfall).isEmpty()
        && groups.get(g).sessions().stream()
            .anyMatch(session ->
                shortfall.rule().lessonIds().contains(session.lesson().id())
                    && !shortfall
                        .limit()
                        .days()
                        .contains(timetable.assignment(session.id()).start().day()));
  }

  private List<Slot> into(int g, PartialTimetable.RuleLimit shortfall) {
    return domains.get(g).stream()
        .filter(start -> shortfall.limit().days().contains(start.day()))
        .toList();
  }
}
