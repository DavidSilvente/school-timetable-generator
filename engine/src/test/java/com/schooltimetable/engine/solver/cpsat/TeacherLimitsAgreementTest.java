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
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup;
import com.schooltimetable.engine.solver.diagnosis.Diagnosis;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * S4 with limits that bind: CP-SAT, greedy, diagnosis and Verifier agree on small, crowded weeks of
 * three Days of four Periods, with several hard and soft limits of each kind.
 */
class TeacherLimitsAgreementTest {

  private static final int CASES = 40;
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(30));

  @Test
  void solversAndDiagnosisAgreeWithTheVerifierUnderTightLimits() {
    Set<SolveStatus> statuses = EnumSet.noneOf(SolveStatus.class);
    Set<SoftConstraint> penalised = EnumSet.noneOf(SoftConstraint.class);
    Set<ConflictGroup.Kind> blamed = EnumSet.noneOf(ConflictGroup.Kind.class);
    int greedyUnderHardLimits = 0;
    for (long seed = 0; seed < CASES; seed++) {
      Problem problem = randomProblem(new Random(seed));
      boolean hasHardLimit =
          problem.teachers().stream()
              .anyMatch(t -> t.limits().stream().anyMatch(TeacherLimit::isHard));

      SolveResult exact = new CpSatSolver().solve(problem, OPTIONS);
      statuses.add(exact.status());
      if (exact.timetable().isPresent()) {
        VerificationReport report = TimetableVerifier.verify(problem, exact.timetable().get());
        assertThat(report.violations()).as("seed %d: CP-SAT violations", seed).isEmpty();
        assertThat(exact.objective().getAsLong())
            .as("seed %d: CP-SAT objective", seed)
            .isEqualTo(report.softScore().total());
        report.softScore().penalties().forEach(p -> penalised.add(p.constraint()));
      }

      SolveResult greedy = new GreedySolver().solve(problem, OPTIONS);
      if (greedy.status() == SolveStatus.FEASIBLE) {
        VerificationReport report =
            TimetableVerifier.verify(problem, greedy.timetable().orElseThrow());
        assertThat(report.violations()).as("seed %d: greedy violations", seed).isEmpty();
        assertThat(greedy.objective().getAsLong())
            .as("seed %d: greedy objective", seed)
            .isEqualTo(report.softScore().total());
        greedyUnderHardLimits += hasHardLimit ? 1 : 0;
      }

      if (exact.status() == SolveStatus.INFEASIBLE) {
        Diagnosis diagnosis = new CpSatDiagnoser().diagnose(problem, OPTIONS);
        assertThat(diagnosis.status())
            .as("seed %d: diagnosis", seed)
            .isEqualTo(Diagnosis.Status.CONFLICT_FOUND);
        if (new CpSatSolver().solve(withoutHardLimits(problem), OPTIONS).status().hasTimetable()) {
          List<ConflictGroup.Kind> limits =
              diagnosis.conflict().stream()
                  .map(ConflictGroup::kind)
                  .filter(k ->
                      k == ConflictGroup.Kind.TEACHER_MAX_DAYS
                          || k == ConflictGroup.Kind.TEACHER_MAX_PERIODS)
                  .toList();
          assertThat(limits).as("seed %d: core %s", seed, diagnosis.conflict()).isNotEmpty();
          blamed.addAll(limits);
        }
      }
    }
    // Guards against a generator too weak to exercise the properties.
    assertThat(statuses).containsExactlyInAnyOrder(SolveStatus.OPTIMAL, SolveStatus.INFEASIBLE);
    assertThat(penalised)
        .contains(SoftConstraint.TEACHER_MAX_DAYS, SoftConstraint.TEACHER_MAX_PERIODS);
    assertThat(blamed)
        .containsExactlyInAnyOrder(
            ConflictGroup.Kind.TEACHER_MAX_DAYS, ConflictGroup.Kind.TEACHER_MAX_PERIODS);
    assertThat(greedyUnderHardLimits).isPositive();
  }

  private static Problem randomProblem(Random random) {
    ProblemBuilder builder =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed"),
                    List.of(
                        new Period("P1", false),
                        new Period("P2", false),
                        new Period("P3", false),
                        new Period("P4", false))))
            .classGroup("A", 20)
            .classGroup("B", 20)
            .classGroup("C", 20)
            .weights(random.nextInt(3), random.nextInt(3), 0, 0);
    for (String id : List.of("T0", "T1", "T2")) {
      builder.teacher(new Teacher(id, id, Set.of(), Set.of(), List.of(), randomLimits(random)));
    }
    int lessons = 5 + random.nextInt(4);
    for (int i = 0; i < lessons; i++) {
      List<Integer> lengths = new ArrayList<>();
      for (int s = random.nextInt(2); s >= 0; s--) {
        lengths.add(1 + random.nextInt(2));
      }
      builder.lesson(
          "L" + i,
          List.of("T" + random.nextInt(3)),
          List.of(List.of("A", "B", "C").get(random.nextInt(3))),
          lengths);
    }
    return builder.build();
  }

  /** Up to two hard and two soft limits of each kind. */
  private static List<TeacherLimit> randomLimits(Random random) {
    List<TeacherLimit> limits = new ArrayList<>();
    for (int i = 0; i < 2; i++) {
      if (random.nextInt(4) == 0) {
        limits.add(TeacherLimit.hard(DAYS, 1 + random.nextInt(2)));
      }
      if (random.nextInt(4) == 0) {
        limits.add(TeacherLimit.hard(PERIODS_PER_DAY, 2 + random.nextInt(2)));
      }
      if (random.nextBoolean()) {
        limits.add(TeacherLimit.soft(DAYS, 1 + random.nextInt(2), 1 + random.nextInt(9)));
      }
      if (random.nextBoolean()) {
        limits.add(
            TeacherLimit.soft(PERIODS_PER_DAY, 1 + random.nextInt(2), 1 + random.nextInt(9)));
      }
    }
    return limits;
  }

  private static Problem withoutHardLimits(Problem problem) {
    List<Teacher> teachers =
        problem.teachers().stream()
            .map(t ->
                new Teacher(
                    t.id(),
                    t.name(),
                    t.unavailable(),
                    t.undesired(),
                    t.undesiredSets(),
                    t.limits().stream().filter(l -> !l.isHard()).toList()))
            .toList();
    return new Problem(
        problem.timeGrid(),
        teachers,
        problem.studentSets(),
        problem.rooms(),
        problem.subjects(),
        problem.lessons(),
        problem.blocks(),
        problem.pins(),
        problem.weights(),
        problem.reference());
  }
}
