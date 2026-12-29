package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.Literal;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup;
import com.schooltimetable.engine.solver.diagnosis.Diagnoser;
import com.schooltimetable.engine.solver.diagnosis.Diagnosis;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Diagnosis mode on CP-SAT: a sufficient set of assumption literals, then shrunk to a minimal one
 * by deletion.
 */
public final class CpSatDiagnoser implements Diagnoser {

  static {
    Loader.loadNativeLibraries();
  }

  @Override
  public Diagnosis diagnose(Problem problem, SolveOptions options) {
    long deadline = System.nanoTime() + options.timeLimit().toNanos();
    DiagnosisModel model = new DiagnosisModel(problem, group -> true);
    model.cpModel().addAssumptions(model.literals().values().toArray(Literal[]::new));
    CpSolver solver = new CpSolver();
    // CP-SAT reports the assumptions behind an infeasibility only when it searches with one worker.
    solver.getParameters().setNumWorkers(1);
    CpSolverStatus status = solve(solver, model, remaining(deadline));
    return switch (status) {
      case OPTIMAL, FEASIBLE -> new Diagnosis(Diagnosis.Status.FEASIBLE, List.of(), false);
      case INFEASIBLE -> shrink(problem, core(solver, model), deadline);
      case UNKNOWN -> new Diagnosis(Diagnosis.Status.UNKNOWN, List.of(), false);
      case MODEL_INVALID, UNRECOGNIZED ->
          throw new IllegalStateException("CP-SAT " + status + ": " + model.cpModel().validate());
    };
  }

  private static List<ConflictGroup> core(CpSolver solver, DiagnosisModel model) {
    Set<Integer> indices = new HashSet<>(solver.sufficientAssumptionsForInfeasibility());
    return model.literals().entrySet().stream()
        .filter(e -> indices.contains(e.getValue().getIndex()))
        .map(Map.Entry::getKey)
        .toList();
  }

  /**
   * Drops every group without which the rest is still infeasible. A re-solve that proves nothing
   * keeps its group, and the conflict is then not known to be minimal.
   */
  private static Diagnosis shrink(Problem problem, List<ConflictGroup> core, long deadline) {
    List<ConflictGroup> conflict = new ArrayList<>(core);
    boolean minimal = true;
    for (ConflictGroup group : core) {
      Duration left = remaining(deadline);
      if (left.isZero()) {
        minimal = false;
        break;
      }
      List<ConflictGroup> rest = conflict.stream().filter(g -> !g.equals(group)).toList();
      switch (solveEnforcing(problem, rest, left)) {
        case INFEASIBLE -> conflict.remove(group);
        case UNKNOWN -> minimal = false;
        default -> {}
      }
    }
    return new Diagnosis(Diagnosis.Status.CONFLICT_FOUND, conflict, minimal);
  }

  /** Solves with exactly {@code enforced} holding, as fixed literals that presolve can remove. */
  static CpSolverStatus solveEnforcing(
      Problem problem, Collection<ConflictGroup> enforced, Duration timeLimit) {
    long deadline = System.nanoTime() + timeLimit.toNanos();
    DiagnosisModel model = new DiagnosisModel(problem, Set.copyOf(enforced)::contains);
    model.literals().values().forEach(literal -> model.cpModel().addEquality(literal, 1));
    // Taken after building the model, so that the build counts against the limit.
    return solve(new CpSolver(), model, remaining(deadline));
  }

  private static CpSolverStatus solve(CpSolver solver, DiagnosisModel model, Duration timeLimit) {
    solver.getParameters().setMaxTimeInSeconds(timeLimit.toNanos() / 1e9);
    return solver.solve(model.cpModel());
  }

  private static Duration remaining(long deadline) {
    return Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
  }
}
