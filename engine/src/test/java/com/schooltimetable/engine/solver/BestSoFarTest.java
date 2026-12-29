package com.schooltimetable.engine.solver;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.model.Timetable;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class BestSoFarTest {

  private final SolveResult search =
      new SolveResult(
          SolveStatus.OPTIMAL,
          Optional.of(new Timetable(List.of())),
          OptionalLong.of(7),
          Duration.ZERO);

  @Test
  void aSearchTimetableThatWasNeverReportedIsKept() {
    BestSoFar best = new BestSoFar(progress -> {}, new Cancellation());

    assertThat(best.result(search)).isEqualTo(search);
  }

  @Test
  void aCancelledSolveWithoutProgressIsUnknown() {
    Cancellation cancellation = new Cancellation();
    BestSoFar best = new BestSoFar(progress -> {}, cancellation);
    cancellation.cancel();

    assertThat(best.result(search))
        .isEqualTo(SolveResult.without(SolveStatus.UNKNOWN, Duration.ZERO));
  }
}
