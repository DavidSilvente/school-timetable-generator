package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverSolutionCallback;
import com.google.ortools.sat.CpSolverStatus;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.BestSoFar;
import com.schooltimetable.engine.solver.Cancellation;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveProgress;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The optimization mode of {@code docs/formalization.md} §2–§5 on CP-SAT (ADR-0001). */
public final class CpSatSolver implements Solver {

  static {
    Loader.loadNativeLibraries();
  }

  private final Supplier<CpSolver> solvers;
  private final Solver warmStarter;
  private final Set<ModelVariant> variants;

  public CpSatSolver() {
    this(CpSolver::new);
  }

  /** For tests, which count the CP-SAT runs. */
  CpSatSolver(Supplier<CpSolver> solvers) {
    this(solvers, new GreedySolver(), Set.of());
  }

  /** For tests, which also watch the warm start. */
  CpSatSolver(Supplier<CpSolver> solvers, Solver warmStarter) {
    this(solvers, warmStarter, Set.of());
  }

  /** For tests, which measure and check the {@link ModelVariant}s. */
  CpSatSolver(Supplier<CpSolver> solvers, Set<ModelVariant> variants) {
    this(solvers, new GreedySolver(), variants);
  }

  CpSatSolver(Supplier<CpSolver> solvers, Solver warmStarter, Set<ModelVariant> variants) {
    this.solvers = solvers;
    this.warmStarter = warmStarter;
    this.variants = Set.copyOf(variants);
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
    TimetableModel model = new TimetableModel(problem, greedy, changesFirst, variants);
    Search search = new Search(solvers, model, options, cancellation, best);
    return best.result(changesFirst ? search.changesFirst() : search.once());
  }

  /** The CP-SAT runs of one solve, which share its time limit and its best Timetable. */
  private record Search(
      Supplier<CpSolver> solvers,
      TimetableModel model,
      SolveOptions options,
      Cancellation cancellation,
      BestSoFar best) {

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

    private SolveResult once(boolean changesFirst) {
      CpSolver solver = solverFor();
      SolveStatus status = run(solver, changesFirst);
      Duration elapsed = best.elapsed();
      return status.hasTimetable()
          ? new SolveResult(
              status,
              Optional.of(model.timetable(solver)),
              OptionalLong.of(Math.round(solver.objectiveValue())),
              elapsed)
          : SolveResult.without(status, elapsed);
    }

    private SolveStatus run(CpSolver solver, boolean changesFirst) {
      CpSolverSolutionCallback onSolution =
          new CpSolverSolutionCallback() {
            @Override
            public void onSolutionCallback() {
              best.offer(
                  changesFirst ? value(model.changedCount()) : 0,
                  value(model.objective()),
                  () -> model.timetable(this::booleanValue));
            }
          };
      // stopSearch does nothing until the search exists, so a cancellation that arrives while it is
      // being created is caught by its first log line.
      solver.getParameters().setLogSearchProgress(true).setLogToStdout(false);
      solver.setLogCallback(line -> {
        if (cancellation.isCancelled()) {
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
      Duration remaining = options.timeLimit().minus(best.elapsed());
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
