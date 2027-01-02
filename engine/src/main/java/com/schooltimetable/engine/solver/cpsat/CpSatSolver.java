package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverSolutionCallback;
import com.google.ortools.sat.CpSolverStatus;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.BestSoFar;
import com.schooltimetable.engine.solver.Cancellation;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveProgress;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The optimization mode of {@code docs/formalization.md} §2–§5 on CP-SAT (ADR-0001).
 *
 * <p>A plain run that proves nothing is followed by a large neighbourhood search: CP-SAT again and
 * again, each time with most Sessions kept at their start. Time limits of {@link #PLAIN_MINIMUM} or
 * less are all for the plain run. A changes-first solve of a Problem with a Reference timetable
 * keeps its two phases and has no such search.
 */
public final class CpSatSolver implements Solver {

  static {
    Loader.loadNativeLibraries();
  }

  /**
   * Before a neighbourhood search, the plain run keeps this part of the time limit (a third), and
   * at least {@link #PLAIN_MINIMUM}: proofs of optimality come from it.
   */
  private static final int PLAIN_DIVISOR = 3;

  private static final Duration PLAIN_MINIMUM = Duration.ofSeconds(15);

  /** The time limit of one step of the neighbourhood search. */
  private static final Duration STEP_LIMIT = Duration.ofSeconds(5);

  /** Runs an action once after a delay, unless it is closed before. */
  interface Alarm {
    Cancellation.Registration set(Duration delay, Runnable action);
  }

  private static final System.Logger LOG = System.getLogger(CpSatSolver.class.getName());

  private final Supplier<CpSolver> solvers;
  private final Solver warmStarter;
  private final boolean neighbourhoods;
  private final Alarm alarm;

  public CpSatSolver() {
    this(CpSolver::new);
  }

  /** For tests, which count the CP-SAT runs. */
  CpSatSolver(Supplier<CpSolver> solvers) {
    this(solvers, new GreedySolver());
  }

  /** For tests, which also watch the warm start. */
  CpSatSolver(Supplier<CpSolver> solvers, Solver warmStarter) {
    this(solvers, warmStarter, true);
  }

  /**
   * For tests and measurements: without {@code neighbourhoods}, the plain run has the whole time
   * limit and no neighbourhood search follows it.
   */
  CpSatSolver(Supplier<CpSolver> solvers, Solver warmStarter, boolean neighbourhoods) {
    this(solvers, warmStarter, neighbourhoods, CpSatSolver::after);
  }

  /** For tests, which ring the alarm that ends the part of the plain run themselves. */
  CpSatSolver(Supplier<CpSolver> solvers, Solver warmStarter, boolean neighbourhoods, Alarm alarm) {
    this.solvers = solvers;
    this.warmStarter = warmStarter;
    this.neighbourhoods = neighbourhoods;
    this.alarm = alarm;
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
    warmStart(warmStarter, problem, options, cancellation, best);
    Optional<Timetable> greedy = best.timetable();
    if (cancellation.isCancelled()) {
      return best.result(SolveResult.without(SolveStatus.UNKNOWN, best.elapsed()));
    }
    boolean changesFirst = options.minimizeChangesFirst() && problem.reference().isPresent();
    TimetableModel model = new TimetableModel(problem, greedy, changesFirst);
    Search search = new Search(solvers, model, options, cancellation, best, alarm);
    if (changesFirst) {
      return best.result(search.changesFirst());
    }
    return best.result(
        neighbourhoods ? search.thenNeighbourhoods(new Neighbourhoods(problem)) : search.once());
  }

  /** An {@link Alarm} on a thread of its own, which is gone once the alarm is closed. */
  static Cancellation.Registration after(Duration delay, Runnable action) {
    ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    var _ = timer.schedule(action, delay.toNanos(), TimeUnit.NANOSECONDS);
    return () -> {
      // Drops the action if it is still waiting; close() waits for it if it is running.
      timer.shutdownNow();
      timer.close();
    };
  }

  /** The CP-SAT runs of one solve, which share its time limit and its best Timetable. */
  private record Search(
      Supplier<CpSolver> solvers,
      TimetableModel model,
      SolveOptions options,
      Cancellation cancellation,
      BestSoFar best,
      Alarm alarm) {

    /**
     * Phase 1 minimizes the changed Sessions; phase 2 minimizes the weighted objective without
     * exceeding that number. The result is OPTIMAL only when both are.
     */
    SolveResult changesFirst() {
      model.minimizeChangesFirst();
      CpSolver solver = solverFor();
      SolveStatus fewest = run(solver, true);
      if (!fewest.hasTimetable()) {
        return SolveResult.without(fewest, best.elapsed());
      }
      if (cancellation.isCancelled()) {
        return SolveResult.without(SolveStatus.UNKNOWN, best.elapsed());
      }
      model.minimizeObjectiveWithin(Math.round(solver.objectiveValue()), model.timetable(solver));
      SolveResult second = once(true);
      // Without a Timetable, phase 1 used up the time limit and its solution still stands.
      return fewest == SolveStatus.OPTIMAL || !second.status().hasTimetable()
          ? second
          : new SolveResult(
              SolveStatus.FEASIBLE, second.timetable(), second.objective(), second.elapsed());
    }

    SolveResult once() {
      return once(false);
    }

    /**
     * The plain run on its part of the time limit (longer while there is no Timetable) and then,
     * unless it proved something, neighbourhood steps on the rest. A step that may move every
     * Session is the whole Problem, so only such a step can prove the result OPTIMAL.
     */
    SolveResult thenNeighbourhoods(Neighbourhoods neighbourhoods) {
      Duration part = options.timeLimit().dividedBy(PLAIN_DIVISOR);
      Duration plain = part.compareTo(PLAIN_MINIMUM) > 0 ? part : PLAIN_MINIMUM;
      if (plain.compareTo(options.timeLimit()) >= 0) {
        return once();
      }
      boolean started = best.timetable().isPresent();
      CpSolver solver = started ? solverFor(plain) : solverFor();
      SolveResult first =
          result(solver, started ? run(solver, false) : runUntilFoundAfter(plain, solver));
      if (first.status() == SolveStatus.OPTIMAL
          || first.status() == SolveStatus.INFEASIBLE
          || cancellation.isCancelled()) {
        return first;
      }
      SolveResult start = best.result(first);
      if (start.timetable().isEmpty()) {
        // Nothing to search around, and the run had the whole time limit.
        return first;
      }
      Timetable current = start.timetable().orElseThrow();
      long cost = start.objective().getAsLong();
      // The greedy Timetable is the start when it beats the run's own.
      if (start.timetable().equals(first.timetable())) {
        model.hint(solver);
      } else {
        model.hint(current);
      }
      while (!cancellation.isCancelled() && best.elapsed().compareTo(options.timeLimit()) < 0) {
        Set<SessionId> free = neighbourhoods.next(current);
        model.fixStarts(current, free);
        CpSolver step = solverFor(STEP_LIMIT);
        SolveStatus status = run(step, false);
        boolean improved = false;
        if (status.hasTimetable()) {
          long found = Math.round(step.objectiveValue());
          improved = found < cost;
          if (found <= cost) {
            current = model.timetable(step);
            cost = found;
            model.hint(step);
          }
          if (improved) {
            LOG.log(
                Level.DEBUG,
                "Neighbourhood step at {0} s, {1} Sessions free: objective {2}",
                best.elapsed().toMillis() / 1000.0,
                free.size(),
                Long.toString(cost));
          }
        }
        if (status == SolveStatus.OPTIMAL && neighbourhoods.isEverything(free)) {
          return new SolveResult(
              status, Optional.of(current), OptionalLong.of(cost), best.elapsed());
        }
        neighbourhoods.solved(
            status == SolveStatus.OPTIMAL,
            improved,
            step.wallTime() < STEP_LIMIT.toSeconds() / 2.0);
      }
      return new SolveResult(
          SolveStatus.FEASIBLE, Optional.of(current), OptionalLong.of(cost), best.elapsed());
    }

    private SolveResult once(boolean changesFirst) {
      CpSolver solver = solverFor();
      return result(solver, run(solver, changesFirst));
    }

    /** What the run of {@code solver} that ended in {@code status} found. */
    private SolveResult result(CpSolver solver, SolveStatus status) {
      Duration elapsed = best.elapsed();
      return status.hasTimetable()
          ? new SolveResult(
              status,
              Optional.of(model.timetable(solver)),
              OptionalLong.of(Math.round(solver.objectiveValue())),
              elapsed)
          : SolveResult.without(status, elapsed);
    }

    /**
     * A run without a Timetable to start from, stopped once {@code part} has passed and there is
     * one. Until then it goes on: ending it would throw away its search for a first Timetable, or
     * for a proof that there is none.
     */
    private SolveStatus runUntilFoundAfter(Duration part, CpSolver solver) {
      AtomicBoolean over = new AtomicBoolean();
      BooleanSupplier done = () -> over.get() && best.timetable().isPresent();
      Runnable endOfPart =
          () -> {
            over.set(true);
            if (done.getAsBoolean()) {
              solver.stopSearch();
            }
          };
      try (var _ = alarm.set(part, endOfPart)) {
        return run(solver, false, done);
      }
    }

    private SolveStatus run(CpSolver solver, boolean changesFirst) {
      return run(solver, changesFirst, () -> false);
    }

    /**
     * @param done asked at each solution and log line: whether the run has done enough, which stops
     *     it as a cancellation does
     */
    private SolveStatus run(CpSolver solver, boolean changesFirst, BooleanSupplier done) {
      CpSolverSolutionCallback onSolution =
          new CpSolverSolutionCallback() {
            @Override
            public void onSolutionCallback() {
              best.offer(
                  changesFirst ? value(model.changedCount()) : 0,
                  value(model.objective()),
                  () -> model.timetable(this::booleanValue));
              if (done.getAsBoolean()) {
                stopSearch();
              }
            }
          };
      // stopSearch does nothing until the search exists, so a cancellation that arrives while it is
      // being created is caught by its first log line.
      solver.getParameters().setLogSearchProgress(true).setLogToStdout(false);
      solver.setLogCallback(line -> {
        if (cancellation.isCancelled() || done.getAsBoolean()) {
          solver.stopSearch();
        }
      });
      CpSolverStatus cpStatus;
      try (var _ = cancellation.onCancel(solver::stopSearch)) {
        cpStatus = solver.solve(model.cpModel(), onSolution);
      }
      return switch (cpStatus) {
        case OPTIMAL -> SolveStatus.OPTIMAL;
        case FEASIBLE -> SolveStatus.FEASIBLE;
        case INFEASIBLE -> SolveStatus.INFEASIBLE;
        case UNKNOWN -> SolveStatus.UNKNOWN;
        case MODEL_INVALID, UNRECOGNIZED ->
            throw new IllegalStateException(
                "CP-SAT " + cpStatus + ": " + model.cpModel().validate());
      };
    }

    /** A CP-SAT solver limited to what is left of the time limit. */
    private CpSolver solverFor() {
      return solverFor(options.timeLimit());
    }

    /** As above, and to {@code most}. */
    private CpSolver solverFor(Duration most) {
      Duration left = options.timeLimit().minus(best.elapsed());
      Duration remaining = left.compareTo(most) < 0 ? left : most;
      CpSolver solver = solvers.get();
      solver.getParameters().setMaxTimeInSeconds(Math.max(remaining.toNanos(), 0) / 1e9);
      return solver;
    }
  }

  /**
   * Without a Reference timetable, CP-SAT's first solutions are worse than the greedy baseline
   * (docs/spike-report.md, criterion 2), so the greedy timetable seeds the search. Greedy gets at
   * most a quarter of the time limit, and what it takes counts against it. CP-SAT may also stop
   * before adopting the hint or with a worse solution, so the greedy timetable stays the best until
   * it is improved.
   */
  private static void warmStart(
      Solver warmStarter,
      Problem problem,
      SolveOptions options,
      Cancellation cancellation,
      BestSoFar best) {
    if (problem.reference().isPresent()) {
      return;
    }
    Duration share = options.timeLimit().dividedBy(4);
    SolveResult greedy =
        warmStarter.solve(
            problem,
            new SolveOptions(share.isZero() ? Duration.ofNanos(1) : share),
            progress -> {},
            cancellation);
    greedy.timetable().ifPresent(t -> best.offer(0, greedy.objective().getAsLong(), () -> t));
  }
}
