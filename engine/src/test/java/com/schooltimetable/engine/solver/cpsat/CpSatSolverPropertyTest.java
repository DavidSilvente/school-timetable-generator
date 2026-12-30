package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.UndesiredSet;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** S4.1 and S4.2 on random Problems, with soft and hard Teacher limits. */
class CpSatSolverPropertyTest {

  private static final int CASES = 40;
  // Only a cap: idle, each case is proven in under 1 s, but a loaded machine needs far more.
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(30));
  private static final List<String> STUDENT_SETS = List.of("A", "B", "A-fr", "A-de", "A-lab");

  @Test
  void randomProblemsPassTheVerifierWithTheSameScore() {
    Set<SolveStatus> statuses = EnumSet.noneOf(SolveStatus.class);
    Set<SoftConstraint> penalised = EnumSet.noneOf(SoftConstraint.class);
    for (long seed = 0; seed < CASES; seed++) {
      long current = seed;
      Problem problem = randomProblem(new Random(seed));
      SolveResult result = new CpSatSolver().solve(problem, OPTIONS);
      statuses.add(result.status());
      result
          .timetable()
          .ifPresent(timetable -> {
            VerificationReport report = TimetableVerifier.verify(problem, timetable);
            assertThat(report.violations()).as("seed %d", current).isEmpty();
            assertThat(result.objective()).hasValue(report.softScore().total());
            report.softScore().penalties().forEach(p -> penalised.add(p.constraint()));
          });
    }
    // Guards against a generator too weak to exercise the property.
    assertThat(statuses).contains(SolveStatus.OPTIMAL, SolveStatus.INFEASIBLE);
    assertThat(penalised).containsExactlyInAnyOrder(SoftConstraint.values());
  }

  private static Problem randomProblem(Random random) {
    ProblemBuilder builder =
        problem()
            .studentSet(classGroup(random, "A", 20))
            .studentSet(classGroup(random, "B", 25))
            .subgroup("A-fr", 10, "A", "language")
            .subgroup("A-de", 10, "A", "language")
            .subgroup("A-lab", 10, "A", "lab")
            .room("R1", 45, "lab")
            .room("R2", 20, "lab")
            .weights(random.nextInt(4), random.nextInt(4), random.nextInt(4), random.nextInt(4));
    for (String id : List.of("T0", "T1", "T2")) {
      builder.teacher(
          new Teacher(
              id,
              id,
              randomSlots(random, 6),
              randomSlots(random, 6),
              randomSets(random),
              randomLimits(random)));
    }
    List<Assignment> reference = new ArrayList<>();
    for (int i = 0; i < 6 + random.nextInt(6); i++) {
      String id = "L" + i;
      List<Integer> lengths = new ArrayList<>();
      for (int s = 0; s <= random.nextInt(3); s++) {
        lengths.add(1 + random.nextInt(2));
        if (random.nextBoolean()) {
          reference.add(at(id, s, random.nextInt(5), random.nextInt(6), "R1"));
        }
      }
      String teacher = "T" + random.nextInt(3);
      List<String> sets = List.of(STUDENT_SETS.get(random.nextInt(STUDENT_SETS.size())));
      if (random.nextInt(4) == 0) {
        builder.lesson(id, List.of(teacher), sets, lengths, "lab");
      } else {
        builder.lesson(id, List.of(teacher), sets, lengths);
      }
    }
    builder.teacher("T3").teacher("T4");
    builder.lesson("FR", "T3", "A-fr", 2, 1).lesson("DE", "T4", "A-de", 2, 1);
    builder.block("B", "FR", "DE");
    if (random.nextBoolean()) {
      builder.pin("FR", 0, 0, 0).pin("FR", 1, 0, 3);
    }
    return builder.reference(reference.toArray(Assignment[]::new)).build();
  }

  private static StudentGroup classGroup(Random random, String id, int size) {
    return new StudentGroup(id, id, size, Optional.empty(), Optional.empty(), randomSets(random));
  }

  private static List<TeacherLimit> randomLimits(Random random) {
    List<TeacherLimit> limits = new ArrayList<>();
    if (random.nextBoolean()) {
      limits.add(
          TeacherLimit.soft(TeacherLimit.Kind.DAYS, 1 + random.nextInt(3), 1 + random.nextInt(5)));
    }
    if (random.nextBoolean()) {
      limits.add(
          TeacherLimit.soft(
              TeacherLimit.Kind.PERIODS_PER_DAY, 1 + random.nextInt(2), 1 + random.nextInt(5)));
    }
    if (random.nextInt(4) == 0) {
      limits.add(TeacherLimit.hard(TeacherLimit.Kind.DAYS, 4));
      limits.add(TeacherLimit.hard(TeacherLimit.Kind.PERIODS_PER_DAY, 4));
    }
    return limits;
  }

  private static List<UndesiredSet> randomSets(Random random) {
    List<UndesiredSet> sets = new ArrayList<>();
    for (int i = 0; i < random.nextInt(3); i++) {
      sets.add(new UndesiredSet(randomSlots(random, 10), 1 + random.nextInt(5)));
    }
    return sets;
  }

  private static Set<Slot> randomSlots(Random random, int upTo) {
    Set<Slot> slots = new HashSet<>();
    for (int i = 0; i < random.nextInt(upTo + 1); i++) {
      slots.add(new Slot(random.nextInt(5), random.nextInt(6)));
    }
    return slots;
  }
}
