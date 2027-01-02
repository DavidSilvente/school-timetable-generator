package com.schooltimetable.engine.validation;

import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.instances.SyntheticInstances;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver;
import java.time.Duration;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** A Problem with a solution never gets a Finding (S3, S6). */
class PreValidatorSoundnessTest {

  private static final int CASES = 600;
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofMillis(200));
  private static final List<String> STUDENT_SETS = List.of("A", "B", "A-fr", "A-de", "A-lab");

  @ParameterizedTest
  @EnumSource(SyntheticInstances.Size.class)
  void plantedInstancesHaveNoFindings(SyntheticInstances.Size size) {
    for (long seed = 1; seed <= 5; seed++) {
      assertThat(PreValidator.check(SyntheticInstances.generate(size, seed).problem()))
          .as("seed %d", seed)
          .isEmpty();
    }
  }

  @Test
  void problemsTheSolverSolvesHaveNoFindings() {
    Set<Check> found = EnumSet.noneOf(Check.class);
    int solved = 0;
    for (long seed = 0; seed < CASES; seed++) {
      Problem problem = randomProblem(new Random(seed));
      List<Finding> findings = PreValidator.check(problem);
      findings.forEach(f -> found.add(f.check()));
      SolveStatus status = new CpSatSolver().solve(problem, OPTIONS).status();
      if (status.hasTimetable()) {
        solved++;
        assertThat(findings).as("seed %d", seed).isEmpty();
      }
    }
    // Guards against a generator too weak to exercise the property.
    assertThat(solved).isGreaterThan(CASES / 10);
    assertThat(found).containsExactlyInAnyOrder(Check.values());
  }

  /** Small and tight, so that every Check fails on some seeds and many Problems are solvable. */
  private static Problem randomProblem(Random random) {
    int days = 1 + random.nextInt(3);
    int periods = 3 + random.nextInt(2);
    ProblemBuilder builder =
        problem()
            .grid(
                new TimeGrid(
                    IntStream.range(0, days).mapToObj(d -> "D" + d).toList(),
                    IntStream.range(0, periods)
                        .mapToObj(p -> new Period("P" + p, p == 1))
                        .toList()))
            .classGroup("A", 20)
            .classGroup("B", 25)
            .subgroup("A-fr", 10, "A", "language")
            .subgroup("A-de", 10, "A", "language")
            .subgroup("A-lab", 10, "A", "lab")
            .room("R1", 22, "lab")
            .room("R2", 12, "lab")
            .room("G", 40, "gym");
    for (int t = 0; t < 4; t++) {
      Set<Slot> unavailable = new HashSet<>();
      for (int i = random.nextInt(4); i > 0; i--) {
        unavailable.add(new Slot(random.nextInt(days), random.nextInt(periods)));
      }
      builder.teacher(new Teacher("T" + t, "T" + t, unavailable, Set.of()));
    }
    int lessons = 1 + random.nextInt(6);
    for (int i = 0; i < lessons; i++) {
      String id = "L" + i;
      List<Integer> lengths =
          IntStream.range(0, 1 + random.nextInt(3))
              .mapToObj(s -> random.nextInt(3) == 0 ? 2 : 1)
              .toList();
      List<String> teachers = List.of("T" + random.nextInt(4));
      List<String> sets = List.of(STUDENT_SETS.get(random.nextInt(STUDENT_SETS.size())));
      int kind = random.nextInt(10);
      if (kind < 3) {
        String type = kind == 0 && random.nextInt(4) == 0 ? "music" : kind == 1 ? "gym" : "lab";
        int roles = random.nextInt(3) == 0 ? 2 : 1;
        builder.lesson(id, teachers, sets, lengths, Collections.nCopies(roles, type));
        if (random.nextInt(3) == 0) {
          int day = random.nextInt(days);
          int period = random.nextInt(periods);
          String[] rooms =
              IntStream.range(0, roles)
                  .mapToObj(r -> List.of("R1", "R2", "G").get(random.nextInt(3)))
                  .toArray(String[]::new);
          builder.pinRooms(id, 0, day, period, rooms);
        }
      } else {
        builder.lesson(id, teachers, sets, lengths);
        if (kind == 3) {
          builder
              .lesson(id + "-b", List.of("T" + random.nextInt(4)), List.of("B"), lengths)
              .block("B" + i, id, id + "-b");
        }
        if (random.nextInt(4) == 0) {
          builder.pin(id, 0, random.nextInt(days), random.nextInt(periods));
        }
      }
    }
    return builder.build();
  }
}
