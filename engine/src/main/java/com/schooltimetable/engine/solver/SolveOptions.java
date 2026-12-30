package com.schooltimetable.engine.solver;

import java.time.Duration;
import java.util.Objects;

/**
 * Limits and mode of one solver run.
 *
 * @param minimizeChangesFirst with a Reference timetable, first minimize the number of changed
 *     Sessions, then the weighted S1–S6 sum among the timetables with that number; without one it
 *     has no effect
 */
public record SolveOptions(Duration timeLimit, boolean minimizeChangesFirst) {

  public SolveOptions {
    Objects.requireNonNull(timeLimit, "timeLimit");
    if (timeLimit.isNegative() || timeLimit.isZero()) {
      throw new IllegalArgumentException("timeLimit must be positive: " + timeLimit);
    }
  }

  public SolveOptions(Duration timeLimit) {
    this(timeLimit, false);
  }
}
