package com.schooltimetable.engine.verifier;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.InvalidProblemException;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Timetable;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** H13 and the spread rules of S2. */
class SpreadRuleTest {

  private static ProblemBuilder base() {
    return problem()
        .teacher("T")
        .teacher("U")
        .classGroup("G", 20)
        .classGroup("H", 20)
        .lesson("L", "T", "G", 2, 1)
        .lesson("M", "U", "H", 1);
  }

  private static VerificationReport verify(ProblemBuilder builder, Assignment... assignments) {
    return TimetableVerifier.verify(builder.build(), new Timetable(List.of(assignments)));
  }

  private static SoftPenalty penalty(String rule, int deviation, long cost) {
    return new SoftPenalty(
        SoftConstraint.SPREAD, EntityKind.SPREAD_RULE, rule, Optional.empty(), deviation, cost);
  }

  private static final List<SessionId> SESSIONS =
      List.of(new SessionId("L", 0), new SessionId("L", 1), new SessionId("M", 0));

  @Test
  void costsTheExcessAndTheShortfallOfEveryDaySet() {
    // Starts: days 0, 0 and 1; the Double period counts once.
    var builder =
        base()
            .softSpread(
                "r",
                7,
                List.of("L", "M"),
                limit(0, 1, 0), // 2 starts: 1 over
                limit(2, 3, 1), // 1 start: 1 short
                limit(2, 2, 2, 3), // none: 2 short
                limit(0, 3, 0, 1)); // 3 starts: within

    VerificationReport report =
        verify(builder, at("L", 0, 0, 0), at("L", 1, 0, 3), at("M", 0, 1, 0));

    assertThat(report.violations()).isEmpty();
    assertThat(report.softScore().penalties()).containsExactly(penalty("r", 4, 28));
    assertThat(report.softScore().sessionsOf(penalty("r", 4, 28))).isEqualTo(SESSIONS);
    assertThat(report.softScore().total()).isEqualTo(28);
    assertThat(report.softScore().total(SoftConstraint.SPREAD)).isEqualTo(28);
  }

  @Test
  void addsEachRuleToTheGlobalSpread() {
    var builder =
        base()
            .softSpread("a", 7, List.of("L"), limit(0, 0, 0))
            .softSpread("b", 3, List.of("M"), limit(1, 1, 0))
            .softSpread("met", 9, List.of("M"), limit(1, 1, 1))
            .weights(0, 100, 0, 0);

    VerificationReport report =
        verify(builder, at("L", 0, 0, 0), at("L", 1, 0, 3), at("M", 0, 1, 0));

    assertThat(report.softScore().penalties())
        .extracting(SoftPenalty::entityId, SoftPenalty::cost)
        .containsExactly(
            org.assertj.core.api.Assertions.tuple("L", 100L),
            org.assertj.core.api.Assertions.tuple("a", 14L),
            org.assertj.core.api.Assertions.tuple("b", 3L));
    assertThat(report.softScore().total(SoftConstraint.SPREAD)).isEqualTo(117);
  }

  @Test
  void reportsAHardRuleOnceAndCostsNothing() {
    var builder = base().hardSpread("r", List.of("L", "M"), limit(0, 1, 0), limit(1, 5, 2));

    VerificationReport report =
        verify(builder, at("L", 0, 0, 0), at("L", 1, 0, 3), at("M", 0, 1, 0));

    assertThat(report.violations())
        .containsExactly(
            new HardViolation(
                HardConstraint.SPREAD_RULE, SESSIONS, List.of("r"), Optional.empty()));
    assertThat(report.softScore().penalties()).isEmpty();
  }

  @Test
  void acceptsAHardRuleWithinItsBounds() {
    var builder = base().hardSpread("r", List.of("L", "M"), limit(2, 2, 0), limit(1, 1, 1, 2));

    assertThat(verify(builder, at("L", 0, 0, 0), at("L", 1, 0, 3), at("M", 0, 1, 0)).violations())
        .isEmpty();
  }

  @Test
  void rejectsARuleItCannotScore() {
    assertThatThrownBy(() -> base().hardSpread("r", List.of("X"), limit(0, 1, 0)).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("X");
    assertThatThrownBy(() -> base().hardSpread("r", List.of("L", "L"), limit(0, 1, 0)).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("L");
    assertThatThrownBy(() -> base().hardSpread("r", List.of("L"), limit(0, 1, 5)).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("5");
    assertThatThrownBy(() ->
            base()
                .hardSpread("r", List.of("L"), limit(0, 1, 0))
                .softSpread("r", 1, List.of("M"), limit(0, 1, 0))
                .build())
        .isInstanceOf(InvalidProblemException.class)
        .hasMessageContaining("r");
    assertThatThrownBy(() -> base().softSpread("r", 0, List.of("L"), limit(0, 1, 0)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> limit(-1, 1, 0)).isInstanceOf(IllegalArgumentException.class);
  }
}
