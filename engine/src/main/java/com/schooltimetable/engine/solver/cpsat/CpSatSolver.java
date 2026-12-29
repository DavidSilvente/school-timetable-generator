package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;

/** The optimization mode of {@code docs/formalization.md} §2–§5 on CP-SAT (ADR-0001). */
public final class CpSatSolver implements Solver {

  static {
    Loader.loadNativeLibraries();
  }

  @Override
  public SolveResult solve(Problem problem, SolveOptions options) {
    long started = System.nanoTime();
    SolveResult greedy = warmStart(problem, options);
    TimetableModel model = new TimetableModel(problem, greedy.timetable());
    Duration remaining = options.timeLimit().minusNanos(System.nanoTime() - started);
    CpSolver solver = new CpSolver();
    solver.getParameters().setMaxTimeInSeconds(Math.max(remaining.toNanos(), 0) / 1e9);

    CpSolverStatus cpStatus = solver.solve(model.cpModel());

    SolveStatus status =
        switch (cpStatus) {
          case OPTIMAL -> SolveStatus.OPTIMAL;
          case FEASIBLE -> SolveStatus.FEASIBLE;
          case INFEASIBLE -> SolveStatus.INFEASIBLE;
          case UNKNOWN -> SolveStatus.UNKNOWN;
          case MODEL_INVALID, UNRECOGNIZED ->
              throw new IllegalStateException(
                  "CP-SAT " + cpStatus + ": " + model.cpModel().validate());
        };
    Duration elapsed = Duration.ofNanos(System.nanoTime() - started);
    SolveResult result =
        status.hasTimetable()
            ? new SolveResult(
                status,
                Optional.of(model.timetable(solver)),
                OptionalLong.of(Math.round(solver.objectiveValue())),
                elapsed)
            : SolveResult.without(status, elapsed);
    return betterOf(result, greedy);
  }

  /**
   * CP-SAT may stop before adopting the hint (no solution at 1 s on the reference instance) or with
   * a worse solution (spike benchmark), so the greedy timetable is returned when it is better. An
   * INFEASIBLE proof is kept: it would contradict the greedy timetable and must surface.
   */
  private static SolveResult betterOf(SolveResult cpSat, SolveResult greedy) {
    if (!greedy.status().hasTimetable() || cpSat.status() == SolveStatus.INFEASIBLE) {
      return cpSat;
    }
    if (cpSat.status().hasTimetable()
        && cpSat.objective().getAsLong() <= greedy.objective().getAsLong()) {
      return cpSat;
    }
    return new SolveResult(
        SolveStatus.FEASIBLE, greedy.timetable(), greedy.objective(), cpSat.elapsed());
  }

  /**
   * Without a Reference timetable, CP-SAT's first solutions are worse than the greedy baseline
   * (docs/spike-report.md, criterion 2), so the greedy timetable seeds the search. It takes well
   * under a second and counts against the time limit.
   */
  private static SolveResult warmStart(Problem problem, SolveOptions options) {
    if (problem.reference().isPresent()) {
      return SolveResult.without(SolveStatus.UNKNOWN, Duration.ZERO);
    }
    return new GreedySolver().solve(problem, options);
  }
}
