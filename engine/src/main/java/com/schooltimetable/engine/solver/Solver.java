package com.schooltimetable.engine.solver;

import com.schooltimetable.engine.model.Problem;
import java.util.function.Consumer;

/**
 * The engine's internal solver interface (ADR-0002): the domain model and the verifier never
 * reference solver types.
 */
public interface Solver {

  /** Solves {@code problem} within {@code options}; never throws for an infeasible problem. */
  default SolveResult solve(Problem problem, SolveOptions options) {
    return solve(problem, options, progress -> {}, new Cancellation());
  }

  /**
   * As {@link #solve(Problem, SolveOptions)}, reporting the best Timetable as it improves.
   *
   * @param listener told each time the best complete Timetable so far changes, synchronously from
   *     the search (one call at a time, possibly on a search worker thread); what it throws is
   *     logged and ignored
   * @param cancellation stops the search; the result then carries the Timetable of the last call to
   *     {@code listener}, or is {@link SolveStatus#UNKNOWN} when there was none
   */
  SolveResult solve(
      Problem problem,
      SolveOptions options,
      Consumer<SolveProgress> listener,
      Cancellation cancellation);
}
