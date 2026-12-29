package com.schooltimetable.engine.solver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.schooltimetable.engine.model.Timetable;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class SolveResultTest {

  private static final Timetable EMPTY = new Timetable(List.of());

  @Test
  void aTimetableAndItsObjectiveArePresentExactlyForOptimalAndFeasible() {
    for (SolveStatus status : SolveStatus.values()) {
      if (status.hasTimetable()) {
        assertThat(new SolveResult(status, Optional.of(EMPTY), OptionalLong.of(3), Duration.ZERO))
            .extracting(SolveResult::status)
            .isEqualTo(status);
        assertThatThrownBy(() -> SolveResult.without(status, Duration.ZERO))
            .isInstanceOf(IllegalArgumentException.class);
      } else {
        assertThat(SolveResult.without(status, Duration.ZERO).timetable()).isEmpty();
        assertThatThrownBy(() ->
                new SolveResult(status, Optional.of(EMPTY), OptionalLong.of(3), Duration.ZERO))
            .isInstanceOf(IllegalArgumentException.class);
      }
    }
  }

  @Test
  void theObjectiveCannotBeMissingWhenTheTimetableIsPresent() {
    assertThatThrownBy(() ->
            new SolveResult(
                SolveStatus.FEASIBLE, Optional.of(EMPTY), OptionalLong.empty(), Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void theElapsedTimeCannotBeNegative() {
    assertThatThrownBy(() -> SolveResult.without(SolveStatus.UNKNOWN, Duration.ofMillis(-1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(SolveResult.without(SolveStatus.UNKNOWN, Duration.ZERO).elapsed()).isZero();
  }

  @Test
  void theTimeLimitMustBePositive() {
    assertThatThrownBy(() -> new SolveOptions(Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SolveOptions(Duration.ofSeconds(-1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(new SolveOptions(Duration.ofSeconds(1)).timeLimit()).hasSeconds(1);
  }
}
