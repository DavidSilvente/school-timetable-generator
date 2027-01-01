package com.schooltimetable.engine.solver.cpsat;

/**
 * Formulations and searches under measurement with {@code ./gradlew :engine:xhsttExperiment}. Only
 * tests choose them: a production solve uses none.
 */
enum ModelVariant {
  /** Interchangeable Sessions start in the order of their indices. */
  SYMMETRY_SLOTS,
  /** Interchangeable Sessions are on Days in the order of their indices. */
  SYMMETRY_DAYS,
  /** A decision strategy on the starts, Day by Day, of the Lessons under soft spread rules. */
  DAY_STRATEGY,
  /** A hint of every variable, the day and count level ones included, not only of x and z. */
  DAY_HINT,
  /** A large neighbourhood search after the plain run, when it proves nothing. */
  LNS
}
