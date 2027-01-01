package com.schooltimetable.engine.solver.greedy;

import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.RoomChoices;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;

/**
 * Greedy construction with a repair phase, deterministic when it ends before the time limit. The
 * construction places pinned Sessions first, then the Sessions a Pin forces on its Block partners,
 * then Lessons with the fewest feasible starts, without going back. When it gets stuck or misses a
 * hard constraint, {@link Repair} goes on from there until the timetable is complete and feasible;
 * the result is {@code UNKNOWN} if the time limit or a cancellation comes first, if the repair
 * stops making progress, or if no timetable is possible.
 */
public final class GreedySolver implements Solver {

  private final LongSupplier nanoTime;
  private final UnaryOperator<BooleanSupplier> repairStop;

  public GreedySolver() {
    this(System::nanoTime, UnaryOperator.identity());
  }

  /**
   * For tests, which stop a solve in the middle of the repair.
   *
   * @param nanoTime the clock of the time limit
   * @param repairStop wraps the stop that {@link Repair}, and nothing else, asks
   */
  GreedySolver(LongSupplier nanoTime, UnaryOperator<BooleanSupplier> repairStop) {
    this.nanoTime = nanoTime;
    this.repairStop = repairStop;
  }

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
    SolveResult result =
        new Construction(problem, options.timeLimit(), cancellation, nanoTime, repairStop).run();
    result.timetable().ifPresent(t -> best.offer(0, result.objective().getAsLong(), () -> t));
    return best.result(result);
  }

  /** Sessions that must share a start: one per Lesson of a Block, or a single Session. */
  record Together(List<Session> sessions, Optional<Slot> fixedStart) {}

  /** A Lesson, or all the Lessons of a Block. */
  private record Unit(String id, List<Together> forced, List<Together> free) {}

  private record Choice(Slot start, List<List<String>> rooms, long cost) {}

  /** One run. */
  private static final class Construction {

    private final Problem problem;
    private final Duration timeLimit;
    private final Cancellation cancellation;
    private final LongSupplier nanoTime;
    private final UnaryOperator<BooleanSupplier> repairStop;
    private final long started;
    private final PartialTimetable timetable;
    private final List<Slot> slots;
    private final Map<SessionId, List<List<String>>> usableRooms = new HashMap<>();

    Construction(
        Problem problem,
        Duration timeLimit,
        Cancellation cancellation,
        LongSupplier nanoTime,
        UnaryOperator<BooleanSupplier> repairStop) {
      this.problem = problem;
      this.timeLimit = timeLimit;
      this.cancellation = cancellation;
      this.nanoTime = nanoTime;
      this.repairStop = repairStop;
      this.started = nanoTime.getAsLong();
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
      Optional<List<Unit>> units = units();
      if (units.isEmpty()) {
        return SolveResult.without(SolveStatus.UNKNOWN, elapsed());
      }
      List<Together> pins = pins();
      Optional<SolveResult> constructed =
          construct(pins, units.get()) ? feasible() : Optional.empty();
      return constructed
          .or(() -> repair(pins, units.get()) ? feasible() : Optional.empty())
          .orElseGet(() -> SolveResult.without(SolveStatus.UNKNOWN, elapsed()));
    }

    /** The complete timetable, unless it misses a hard constraint or there was a stop. */
    private Optional<SolveResult> feasible() {
      if (stopped()) {
        return Optional.empty();
      }
      Timetable result =
          new Timetable(
              problem.sessions().stream().map(s -> timetable.assignment(s.id())).toList());
      VerificationReport report = TimetableVerifier.verify(problem, result);
      // Construction does not steer towards the minimum of a hard spread rule (H13).
      if (!report.isFeasible()) {
        return Optional.empty();
      }
      long objective = report.softScore().total();
      return Optional.of(
          new SolveResult(
              SolveStatus.FEASIBLE, Optional.of(result), OptionalLong.of(objective), elapsed()));
    }

    /** One unit per Block or unblocked Lesson, by id; empty if the Pins exceed the Sessions. */
    private Optional<List<Unit>> units() {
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
          return Optional.empty();
        }
        units.add(unit.get());
      }
      units.sort(Comparator.comparing(Unit::id));
      return Optional.of(units);
    }

    /** The pinned Sessions; those that leave no choice of Room go first. */
    private List<Together> pins() {
      Comparator<Pin> order =
          Comparator.<Pin>comparingInt(pin -> rooms(session(pin)).size())
              .thenComparing(Pin::session);
      return problem.pins().stream()
          .sorted(order)
          .map(pin -> new Together(List.of(session(pin)), Optional.of(pin.start())))
          .toList();
    }

    /** Places group after group and stops at the first one that has no feasible start. */
    private boolean construct(List<Together> pins, List<Unit> units) {
      if (!pins.stream().allMatch(this::placeBest)) {
        return false;
      }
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
      return units.stream()
          .sorted(Comparator.comparing(feasibleStarts::get))
          .allMatch(unit -> unit.free().stream().allMatch(this::placeBest));
    }

    private boolean repair(List<Together> pins, List<Unit> units) {
      List<Together> groups = new ArrayList<>(pins);
      units.forEach(unit -> groups.addAll(unit.forced()));
      units.forEach(unit -> groups.addAll(unit.free()));
      // The starts each group could take in an empty week.
      PartialTimetable empty = new PartialTimetable(problem);
      List<List<Slot>> domains = new ArrayList<>();
      for (Together group : groups) {
        if (stopped()) {
          return false;
        }
        domains.add(
            group.fixedStart().map(List::of).orElse(slots).stream()
                .filter(start -> tryAt(empty, group, start).isPresent())
                .toList());
      }
      return new Repair(timetable, groups, domains, this::rooms, repairStop.apply(this::stopped))
          .run();
    }

    private Session session(Pin pin) {
      return problem.session(pin.session()).orElseThrow();
    }

    /**
     * The usable choices of Rooms of a Session, one per role (H3, H6, H7, pinned Rooms); one empty
     * choice if none is due.
     */
    private List<List<String>> rooms(Session session) {
      return usableRooms.computeIfAbsent(session.id(), id -> usableRooms(session));
    }

    private List<List<String>> usableRooms(Session session) {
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
          .mapToInt(group ->
              (int) slots.stream().filter(s -> tryAt(timetable, group, s).isPresent()).count())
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
        Optional<Choice> choice = tryAt(timetable, group, start);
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
    private Optional<Choice> tryAt(PartialTimetable timetable, Together group, Slot start) {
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
      return Duration.ofNanos(nanoTime.getAsLong() - started);
    }

    private boolean stopped() {
      return cancellation.isCancelled() || elapsed().compareTo(timeLimit) > 0;
    }
  }
}
