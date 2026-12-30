package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.problem;
import static com.schooltimetable.engine.model.TeacherLimit.Kind.DAYS;
import static com.schooltimetable.engine.model.TeacherLimit.Kind.PERIODS_PER_DAY;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** H11, H12, S5 and S6 in the model: two Days of three Periods. */
class CpSatTeacherLimitsTest {

  private static ProblemBuilder limited(TeacherLimit limit) {
    return problem()
        .grid(
            new TimeGrid(
                List.of("Mon", "Tue"),
                List.of(new Period("P1", false), new Period("P2", false), new Period("P3", false))))
        .teacher(new Teacher("T", "T", Set.of(), Set.of(), List.of(), List.of(limit)))
        .classGroup("G", 30);
  }

  private static SolveResult solve(Problem problem) {
    return new CpSatSolver().solve(problem, new SolveOptions(Duration.ofSeconds(30)));
  }

  private static void assertOptimal(Problem problem, long objective) {
    SolveResult result = solve(problem);
    assertThat(result.status()).isEqualTo(SolveStatus.OPTIMAL);
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(objective);
    assertThat(report.softScore().total()).isEqualTo(objective);
  }

  @Test
  void paysTheCheapestExcessOfASoftDailyMaximum() {
    // Three Periods on two Days of at most one each: one is above the maximum.
    assertOptimal(
        limited(TeacherLimit.soft(PERIODS_PER_DAY, 1, 10)).lesson("L", "T", "G", 1, 1, 1).build(),
        10);
  }

  @Test
  void paysTheCheapestExcessOfASoftMaximumOfDays() {
    // Four Periods do not fit in one Day of three.
    assertOptimal(
        limited(TeacherLimit.soft(DAYS, 1, 10)).lesson("L", "T", "G", 1, 1, 1, 1).build(), 10);
  }

  @Test
  void keepsAHardDailyMaximum() {
    assertOptimal(
        limited(TeacherLimit.hard(PERIODS_PER_DAY, 1)).lesson("L", "T", "G", 1, 1).build(), 0);
    assertThat(
            solve(
                    limited(TeacherLimit.hard(PERIODS_PER_DAY, 1))
                        .lesson("L", "T", "G", 1, 1, 1)
                        .build())
                .status())
        .isEqualTo(SolveStatus.INFEASIBLE);
  }

  @Test
  void keepsAHardMaximumOfDays() {
    assertOptimal(limited(TeacherLimit.hard(DAYS, 1)).lesson("L", "T", "G", 1, 2).build(), 0);
    assertThat(
            solve(limited(TeacherLimit.hard(DAYS, 1)).lesson("L", "T", "G", 1, 1, 1, 1).build())
                .status())
        .isEqualTo(SolveStatus.INFEASIBLE);
  }
}
