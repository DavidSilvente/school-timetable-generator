package com.schooltimetable.engine.solver;

import java.time.Duration;
import java.util.Objects;

/** Limits of one solver run. */
public record SolveOptions(Duration timeLimit) {

  public SolveOptions {
    Objects.requireNonNull(timeLimit, "timeLimit");
    if (timeLimit.isNegative() || timeLimit.isZero()) {
      throw new IllegalArgumentException("timeLimit must be positive: " + timeLimit);
    }
  }
}
