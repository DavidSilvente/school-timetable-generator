package com.schooltimetable.engine.verifier;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static com.schooltimetable.engine.model.TeacherLimit.Kind.DAYS;
import static com.schooltimetable.engine.model.TeacherLimit.Kind.PERIODS_PER_DAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.Timetable;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** H11, H12, S5 and S6. */
class TeacherLimitsTest {

  private static ProblemBuilder limited(TeacherLimit... limits) {
    return problem()
        .teacher(new Teacher("T", "T", Set.of(), Set.of(), List.of(), List.of(limits)))
        .classGroup("G1", 30)
        .classGroup("G2", 30);
  }

  private static VerificationReport verify(ProblemBuilder builder, Assignment... assignments) {
    return TimetableVerifier.verify(builder.build(), new Timetable(List.of(assignments)));
  }

  private static SessionId id(String lesson, int index) {
    return new SessionId(lesson, index);
  }

  private static SoftPenalty days(int count, long cost) {
    return new SoftPenalty(
        SoftConstraint.TEACHER_MAX_DAYS, EntityKind.TEACHER, "T", Optional.empty(), count, cost);
  }

  private static SoftPenalty periods(int day, int count, long cost) {
    return new SoftPenalty(
        SoftConstraint.TEACHER_MAX_PERIODS, EntityKind.TEACHER, "T", Optional.of(day), count, cost);
  }

  @Test
  void costsTheWeightForEachBusyDayAboveTheMaximum() {
    var builder = limited(TeacherLimit.soft(DAYS, 1, 7)).lesson("L1", "T", "G1", 1, 1, 1);

    VerificationReport report =
        verify(builder, at("L1", 0, 0, 0), at("L1", 1, 1, 0), at("L1", 2, 3, 0));

    assertThat(report.violations()).isEmpty();
    assertThat(report.softScore().penalties()).containsExactly(days(2, 14));
    assertThat(report.softScore().sessionsOf(days(2, 14)))
        .containsExactly(id("L1", 0), id("L1", 1), id("L1", 2));
    assertThat(report.softScore().total()).isEqualTo(14);
  }

  @Test
  void costsTheWeightForEachPeriodAboveTheDailyMaximum() {
    var builder =
        limited(TeacherLimit.soft(PERIODS_PER_DAY, 1, 5))
            .lesson("L1", "T", "G1", 1, 2)
            .lesson("L2", "T", "G2", 1);

    // Day 0 has three busy Periods and Day 1 one.
    VerificationReport report =
        verify(builder, at("L1", 0, 0, 0), at("L1", 1, 0, 3), at("L2", 0, 1, 0));

    assertThat(report.violations()).isEmpty();
    assertThat(report.softScore().penalties()).containsExactly(periods(0, 2, 10));
    assertThat(report.softScore().sessionsOf(periods(0, 2, 10)))
        .containsExactly(id("L1", 0), id("L1", 1));
  }

  @Test
  void addsUpSeveralSoftLimitsAndTheOtherPenalties() {
    var builder =
        limited(
                TeacherLimit.soft(DAYS, 1, 7),
                TeacherLimit.soft(DAYS, 0, 1),
                TeacherLimit.soft(PERIODS_PER_DAY, 1, 5))
            .lesson("L1", "T", "G1", 1, 1, 1)
            .weights(3, 0, 0, 0);

    VerificationReport report =
        verify(builder, at("L1", 0, 0, 0), at("L1", 1, 0, 2), at("L1", 2, 1, 0));

    // Gaps 3 + 3 (Teacher and G1), days 7 and 2, periods 5.
    assertThat(report.softScore().total(SoftConstraint.TEACHER_MAX_DAYS)).isEqualTo(9);
    assertThat(report.softScore().total(SoftConstraint.TEACHER_MAX_PERIODS)).isEqualTo(5);
    assertThat(report.softScore().total()).isEqualTo(20);
  }

  @Test
  void costsNothingWithinTheMaximum() {
    var builder =
        limited(TeacherLimit.soft(DAYS, 2, 7), TeacherLimit.hard(PERIODS_PER_DAY, 2))
            .lesson("L1", "T", "G1", 2, 1);

    VerificationReport report = verify(builder, at("L1", 0, 0, 0), at("L1", 1, 1, 0));

    assertThat(report.violations()).isEmpty();
    assertThat(report.softScore().penalties()).isEmpty();
  }

  @Test
  void countsAPeriodOnceHoweverManySessionsClashInIt() {
    var builder =
        limited(TeacherLimit.soft(PERIODS_PER_DAY, 1, 5))
            .lesson("L1", "T", "G1", 1)
            .lesson("L2", "T", "G2", 1);

    VerificationReport report = verify(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 0));

    assertThat(report.violations())
        .extracting(HardViolation::constraint)
        .containsExactly(HardConstraint.TEACHER_CLASH);
    assertThat(report.softScore().penalties()).isEmpty();
  }

  @Test
  void reportsAHardMaximumOfDaysWithoutScoringIt() {
    var builder = limited(TeacherLimit.hard(DAYS, 1)).lesson("L1", "T", "G1", 1, 1);

    VerificationReport report = verify(builder, at("L1", 0, 0, 0), at("L1", 1, 1, 0));

    assertThat(report.violations())
        .containsExactly(
            new HardViolation(
                HardConstraint.TEACHER_MAX_DAYS,
                List.of(id("L1", 0), id("L1", 1)),
                List.of("T"),
                Optional.empty()));
    assertThat(report.softScore().penalties()).isEmpty();
  }

  @Test
  void reportsAHardDailyMaximumAtTheFirstPeriodAboveIt() {
    var builder = limited(TeacherLimit.hard(PERIODS_PER_DAY, 1)).lesson("L1", "T", "G1", 1, 1, 1);

    VerificationReport report =
        verify(builder, at("L1", 0, 0, 0), at("L1", 1, 0, 4), at("L1", 2, 1, 0));

    assertThat(report.violations())
        .containsExactly(
            new HardViolation(
                HardConstraint.TEACHER_MAX_PERIODS,
                List.of(id("L1", 0), id("L1", 1)),
                List.of("T"),
                Optional.of(new Slot(0, 4))));
    assertThat(report.softScore().penalties()).isEmpty();
  }

  @Test
  void rejectsANegativeMaximumAndAWeightThatIsNotPositive() {
    assertThatThrownBy(() -> TeacherLimit.hard(DAYS, -1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> TeacherLimit.soft(DAYS, 1, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
