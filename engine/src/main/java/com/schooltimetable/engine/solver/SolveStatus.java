package com.schooltimetable.engine.solver;

/** Outcome of a solver run. */
public enum SolveStatus {
  /** A complete Timetable proved optimal. */
  OPTIMAL,
  /** A complete Timetable, optimality not proved. */
  FEASIBLE,
  /** Proved that no Timetable satisfies the hard constraints. */
  INFEASIBLE,
  /** No complete Timetable within the limits, and infeasibility not proved. */
  UNKNOWN;

  /** Whether a result with this status carries a Timetable. */
  public boolean hasTimetable() {
    return this == OPTIMAL || this == FEASIBLE;
  }
}
