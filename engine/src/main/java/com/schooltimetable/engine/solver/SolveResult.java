package com.schooltimetable.engine.solver;

import com.schooltimetable.engine.model.Timetable;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Result of a solver run.
 *
 * @param timetable present exactly when {@link SolveStatus#hasTimetable()}, with one Assignment per
 *     Session
 * @param objective the solver's own value of the weighted S1–S4 sum for {@code timetable}; present
 *     exactly when the timetable is
 */
public record SolveResult(
    SolveStatus status, Optional<Timetable> timetable, OptionalLong objective, Duration elapsed) {

  public SolveResult {
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(timetable, "timetable");
    Objects.requireNonNull(objective, "objective");
    Objects.requireNonNull(elapsed, "elapsed");
    if (elapsed.isNegative()) {
      throw new IllegalArgumentException("elapsed must not be negative: " + elapsed);
    }
    if (timetable.isPresent() != status.hasTimetable()
        || objective.isPresent() != status.hasTimetable()) {
      throw new IllegalArgumentException(
          "a timetable and its objective are present exactly for OPTIMAL and FEASIBLE: " + status);
    }
  }

  /** A result without a Timetable. */
  public static SolveResult without(SolveStatus status, Duration elapsed) {
    return new SolveResult(status, Optional.empty(), OptionalLong.empty(), elapsed);
  }
}
