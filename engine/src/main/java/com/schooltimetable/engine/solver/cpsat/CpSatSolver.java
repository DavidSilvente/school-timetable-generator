package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/** The optimization mode of {@code docs/formalization.md} §2–§5 on CP-SAT (ADR-0001). */
public final class CpSatSolver implements Solver {

  static {
    Loader.loadNativeLibraries();
  }

  /** How H1–H3 are stated (formalization §5). */
  public enum Encoding {
    /** At most one occupancy literal per resource and Slot. */
    AT_MOST_ONE,
    /** Interval variables and NoOverlap per resource on the axis day·n + period. */
    NO_OVERLAP
  }

  private final Encoding encoding;

  public CpSatSolver(Encoding encoding) {
    this.encoding = Objects.requireNonNull(encoding, "encoding");
  }

  @Override
  public SolveResult solve(Problem problem, SolveOptions options) {
    long started = System.nanoTime();
    TimetableModel model = new TimetableModel(problem, encoding);
    CpSolver solver = new CpSolver();
    solver.getParameters().setMaxTimeInSeconds(options.timeLimit().toNanos() / 1e9);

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
    if (!status.hasTimetable()) {
      return SolveResult.without(status, elapsed);
    }
    return new SolveResult(
        status,
        Optional.of(model.timetable(solver)),
        OptionalLong.of(Math.round(solver.objectiveValue())),
        elapsed);
  }
}
