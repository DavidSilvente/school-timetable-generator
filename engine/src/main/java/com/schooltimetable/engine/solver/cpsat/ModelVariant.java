package com.schooltimetable.engine.solver.cpsat;

/**
 * Formulations under measurement with {@code ./gradlew :engine:xhsttExperiment}. Only tests choose
 * them: a production solve uses none.
 */
enum ModelVariant {
  /** Interchangeable Sessions start in the order of their indices. */
  SYMMETRY_SLOTS,
  /** Interchangeable Sessions are on Days in the order of their indices. */
  SYMMETRY_DAYS
}
