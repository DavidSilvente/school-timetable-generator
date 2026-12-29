package com.schooltimetable.engine.solver;

import com.schooltimetable.engine.model.Problem;

/**
 * The engine's internal solver interface (ADR-0002): the domain model and the verifier never
 * reference solver types.
 */
public interface Solver {

  /** Solves {@code problem} within {@code options}; never throws for an infeasible problem. */
  SolveResult solve(Problem problem, SolveOptions options);
}
