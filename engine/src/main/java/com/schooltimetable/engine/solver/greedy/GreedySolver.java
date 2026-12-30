package com.schooltimetable.engine.solver.greedy;

import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.RoomChoices;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.BestSoFar;
import com.schooltimetable.engine.solver.Cancellation;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveProgress;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * Greedy construction baseline: deterministic, no search and no backtracking. Pinned Sessions go
 * first, then the Sessions a Pin forces on its Block partners, then Lessons with the fewest
 * feasible starts.
 */
public final class GreedySolver implements Solver {

  @Override
  public SolveResult solve(
      Problem problem,
      SolveOptions options,
      Consumer<SolveProgress> listener,
      Cancellation cancellation) {
    BestSoFar best = new BestSoFar(listener, cancellation);
    if (cancellation.isCancelled()) {
      return SolveResult.without(SolveStatus.UNKNOWN, best.elapsed());
    }
    SolveResult result = new Construction(problem, options.timeLimit(), cancellation).run();
    result.timetable().ifPresent(t -> best.offer(0, result.objective().getAsLong(), () -> t));
    return best.result(result);
  }

  /** Sessions that must share a start: one per Lesson of a Block, or a single Session. */
  private record Together(List<Session> sessions, Optional<Slot> fixedStart) {}

  /** A Lesson, or all the Lessons of a Block. */
  private record Unit(String id, List<Together> forced, List<Together> free) {}

  private record Choice(Slot start, List<List<String>> rooms, long cost) {}

  /** One run. */
  private static final class Construction {

    private final Problem problem;
    private final Duration timeLimit;
    private final Cancellation cancellation;
    private final long started = System.nanoTime();
    private final PartialTimetable timetable;
    private final List<Slot> slots;

    Construction(Problem problem, Duration timeLimit, Cancellation cancellation) {
      this.problem = problem;
      this.timeLimit = timeLimit;
      this.cancellation = cancellation;
      this.timetable = new PartialTimetable(problem);
      this.slots =
          IntStream.range(0, problem.timeGrid().dayCount())
              .boxed()
              .flatMap(day ->
                  IntStream.range(0, problem.timeGrid().periodCount())
                      .mapToObj(period -> new Slot(day, period)))
              .toList();
    }

    SolveResult run() {
      if (!placeAll() || stopped()) {
        return SolveResult.without(SolveStatus.UNKNOWN, elapsed());
      }
      Timetable result =
          new Timetable(
              problem.sessions().stream().map(s -> timetable.assignment(s.id())).toList());
      VerificationReport report = TimetableVerifier.verify(problem, result);
      // Construction does not steer towards the minimum of a hard spread rule (H13).
      if (!report.isFeasible()) {
        return SolveResult.without(SolveStatus.UNKNOWN, elapsed());
      }
      long objective = report.softScore().total();
      return new SolveResult(
          SolveStatus.FEASIBLE, Optional.of(result), OptionalLong.of(objective), elapsed());
    }

    private boolean placeAll() {
      if (!placePins()) {
        return false;
      }
      List<Unit> units = new ArrayList<>();
      Set<String> seen = new HashSet<>();
      for (Lesson lesson : problem.lessons()) {
        if (seen.contains(lesson.id())) {
          continue;
        }
        List<Lesson> lessons =
            problem
                .blockOf(lesson.id())
                .map(SimultaneousBlock::lessonIds)
                .map(ids -> ids.stream().map(id -> problem.lesson(id).orElseThrow()).toList())
                .orElse(List.of(lesson));
        lessons.forEach(l -> seen.add(l.id()));
        Optional<Unit> unit = unit(lessons);
        if (unit.isEmpty()) {
          return false;
        }
        units.add(unit.get());
      }
      units.sort(Comparator.comparing(Unit::id));
      for (Unit unit : units) {
        if (!unit.forced().stream().allMatch(this::placeBest)) {
          return false;
        }
      }
      // Counted once, after every forced placement; the sort is stable, so ties stay in id order.
      Map<Unit, Integer> feasibleStarts = new LinkedHashMap<>();
      for (Unit unit : units) {
        feasibleStarts.put(unit, feasibleStarts(unit));
      }
      units.sort(Comparator.comparing(feasibleStarts::get));
      return units.stream().allMatch(unit -> unit.free().stream().allMatch(this::placeBest));
    }

    /** Places every Pin; those that leave no choice of Room go first. */
    private boolean placePins() {
      Comparator<Pin> order =
          Comparator.<Pin>comparingInt(pin -> rooms(session(pin)).size())
              .thenComparing(Pin::session);
      for (Pin pin : problem.pins().stream().sorted(order).toList()) {
        if (!placeBest(new Together(List.of(session(pin)), Optional.of(pin.start())))) {
          return false;
        }
      }
      return true;
    }

    private Session session(Pin pin) {
      return problem.session(pin.session()).orElseThrow();
    }

    /**
     * The usable choices of Rooms of a Session, one per role (H3, H6, H7, pinned Rooms); one empty
     * choice if none is due.
     */
    private List<List<String>> rooms(Session session) {
      Lesson lesson = session.lesson();
      long students =
          lesson.studentSetIds().stream()
              .mapToLong(id -> problem.studentSet(id).orElseThrow().size())
              .sum();
      List<Optional<String>> pinned =
          problem.pinOf(session.id()).map(Pin::roomIds).orElse(List.of());
      List<List<String>> byRole = new ArrayList<>();
      for (int role = 0; role < lesson.roomTypes().size(); role++) {
        String type = lesson.roomTypes().get(role);
        Optional<String> fixed = role < pinned.size() ? pinned.get(role) : Optional.empty();
        byRole.add(
            problem.rooms().stream()
                .filter(room -> room.type().equals(type))
                .filter(room -> room.capacity() >= students)
                .map(Room::id)
                .filter(id -> fixed.isEmpty() || fixed.get().equals(id))
                .sorted()
                .toList());
      }
      return RoomChoices.distinct(byRole);
    }

    /**
     * Splits the unpinned Sessions of the Lessons into groups sharing a start. For each length the
     * Lessons must use the same multiset of starts (H9), so a start pinned in one Lesson is forced
     * on the others, whatever the position of their Sessions. Empty if the Pins exceed the
     * Sessions.
     */
    private Optional<Unit> unit(List<Lesson> lessons) {
      List<Together> forced = new ArrayList<>();
      List<Together> free = new ArrayList<>();
      for (int length = 2; length >= 1; length--) {
        List<List<Session>> unpinned = new ArrayList<>();
        List<Map<Slot, Integer>> pinned = new ArrayList<>();
        Map<Slot, Integer> required = new TreeMap<>();
        int count = 0;
        for (Lesson lesson : lessons) {
          List<Session> own = new ArrayList<>();
          Map<Slot, Integer> ownPins = new TreeMap<>();
          count = 0;
          for (Session session : lesson.sessions()) {
            if (session.length() == length) {
              count++;
              problem
                  .pinOf(session.id())
                  .ifPresentOrElse(
                      pin -> ownPins.merge(pin.start(), 1, Integer::sum), () -> own.add(session));
            }
          }
          ownPins.forEach((start, times) -> required.merge(start, times, Math::max));
          unpinned.add(own);
          pinned.add(ownPins);
        }
        if (required.values().stream().mapToInt(Integer::intValue).sum() > count) {
          return Optional.empty();
        }
        int[] used = new int[lessons.size()];
        required.forEach((start, times) -> {
          for (int occurrence = 0; occurrence < times; occurrence++) {
            List<Session> partners = new ArrayList<>();
            for (int i = 0; i < unpinned.size(); i++) {
              if (times - pinned.get(i).getOrDefault(start, 0) > occurrence) {
                partners.add(unpinned.get(i).get(used[i]++));
              }
            }
            if (!partners.isEmpty()) {
              forced.add(together(partners, Optional.of(start)));
            }
          }
        });
        // Every Lesson now has the same number of Sessions left.
        for (int k = 0; used[0] + k < unpinned.get(0).size(); k++) {
          List<Session> group = new ArrayList<>();
          for (int i = 0; i < unpinned.size(); i++) {
            group.add(unpinned.get(i).get(used[i] + k));
          }
          free.add(together(group, Optional.empty()));
        }
      }
      String id = lessons.stream().map(Lesson::id).min(Comparator.naturalOrder()).orElseThrow();
      return Optional.of(new Unit(id, forced, free));
    }

    /**
     * Orders the Sessions with the fewest usable choices of Rooms first. Rooms of one type are
     * nested by capacity, so for Sessions of one role choosing in this order finds distinct Rooms
     * whenever they exist.
     */
    private Together together(List<Session> sessions, Optional<Slot> fixedStart) {
      return new Together(
          sessions.stream()
              .sorted(
                  Comparator.<Session>comparingInt(s -> rooms(s).size()).thenComparing(Session::id))
              .toList(),
          fixedStart);
    }

    /** The fewest feasible starts among the unit's free groups. */
    private int feasibleStarts(Unit unit) {
      return unit.free().stream()
          .mapToInt(group -> (int) slots.stream().filter(s -> tryAt(group, s).isPresent()).count())
          .min()
          .orElse(0);
    }

    /** Places the group at its cheapest feasible start; ties go to the first Slot. */
    private boolean placeBest(Together group) {
      Choice best = null;
      for (Slot start : group.fixedStart().map(List::of).orElse(slots)) {
        if (stopped()) {
          return false;
        }
        Optional<Choice> choice = tryAt(group, start);
        if (choice.isPresent() && (best == null || choice.get().cost() < best.cost())) {
          best = choice.get();
        }
      }
      if (best == null) {
        return false;
      }
      for (int i = 0; i < group.sessions().size(); i++) {
        timetable.place(group.sessions().get(i), best.start(), best.rooms().get(i));
      }
      return true;
    }

    /** The cheapest Rooms and total cost of the group at this start, leaving nothing placed. */
    private Optional<Choice> tryAt(Together group, Slot start) {
      List<List<String>> chosen = new ArrayList<>();
      long total = 0;
      for (Session session : group.sessions()) {
        List<String> bestRooms = List.of();
        long bestCost = Long.MAX_VALUE;
        for (List<String> rooms : rooms(session)) {
          if (timetable.canPlace(session, start, rooms)) {
            long cost = timetable.place(session, start, rooms);
            timetable.remove(session);
            if (cost < bestCost) {
              bestRooms = rooms;
              bestCost = cost;
            }
          }
        }
        if (bestCost == Long.MAX_VALUE) {
          break;
        }
        timetable.place(session, start, bestRooms);
        chosen.add(bestRooms);
        total += bestCost;
      }
      group.sessions().subList(0, chosen.size()).forEach(timetable::remove);
      return chosen.size() == group.sessions().size()
          ? Optional.of(new Choice(start, chosen, total))
          : Optional.empty();
    }

    private Duration elapsed() {
      return Duration.ofNanos(System.nanoTime() - started);
    }

    private boolean stopped() {
      return cancellation.isCancelled() || elapsed().compareTo(timeLimit) > 0;
    }
  }
}
