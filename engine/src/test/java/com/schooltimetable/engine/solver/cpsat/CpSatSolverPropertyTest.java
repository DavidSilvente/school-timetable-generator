package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver.Encoding;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** S4.1 and S4.2 on random Problems; proved results must agree between the two encodings. */
class CpSatSolverPropertyTest {

  private static final int CASES = 40;
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofMillis(500));
  private static final List<String> STUDENT_SETS = List.of("A", "B", "A-fr", "A-de", "A-lab");

  @Test
  void randomProblemsPassTheVerifierWithTheSameScore() {
    Set<SolveStatus> statuses = EnumSet.noneOf(SolveStatus.class);
    Set<SoftConstraint> penalised = EnumSet.noneOf(SoftConstraint.class);
    for (long seed = 0; seed < CASES; seed++) {
      Problem problem = randomProblem(new Random(seed));
      List<SolveResult> results = new ArrayList<>();
      for (Encoding encoding : Encoding.values()) {
        SolveResult result = new CpSatSolver(encoding).solve(problem, OPTIONS);
        statuses.add(result.status());
        results.add(result);
        result
            .timetable()
            .ifPresent(timetable -> {
              VerificationReport report = TimetableVerifier.verify(problem, timetable);
              assertThat(report.violations()).as("%s", encoding).isEmpty();
              assertThat(result.objective()).hasValue(report.softScore().total());
              report.softScore().penalties().forEach(p -> penalised.add(p.constraint()));
            });
      }
      if (results.stream().allMatch(CpSatSolverPropertyTest::proved)) {
        assertThat(results.get(1).status()).as("seed %d", seed).isEqualTo(results.get(0).status());
        assertThat(results.get(1).objective())
            .as("seed %d", seed)
            .isEqualTo(results.get(0).objective());
      }
    }
    // Guards against a generator too weak to exercise the property.
    assertThat(statuses).contains(SolveStatus.OPTIMAL, SolveStatus.INFEASIBLE);
    assertThat(penalised).containsExactlyInAnyOrder(SoftConstraint.values());
  }

  private static boolean proved(SolveResult result) {
    return result.status() == SolveStatus.OPTIMAL || result.status() == SolveStatus.INFEASIBLE;
  }

  private static Problem randomProblem(Random random) {
    ProblemBuilder builder =
        problem()
            .classGroup("A", 20)
            .classGroup("B", 25)
            .subgroup("A-fr", 10, "A", "language")
            .subgroup("A-de", 10, "A", "language")
            .subgroup("A-lab", 10, "A", "lab")
            .room("R1", 45, "lab")
            .room("R2", 20, "lab")
            .weights(random.nextInt(4), random.nextInt(4), random.nextInt(4), random.nextInt(4));
    for (String id : List.of("T0", "T1", "T2")) {
      builder.teacher(new Teacher(id, id, randomSlots(random, 6), randomSlots(random, 6)));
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

  private static Set<Slot> randomSlots(Random random, int upTo) {
    Set<Slot> slots = new HashSet<>();
    for (int i = 0; i < random.nextInt(upTo + 1); i++) {
      slots.add(new Slot(random.nextInt(5), random.nextInt(6)));
    }
    return slots;
  }
}
