package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.diagnosis.Diagnosis;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Spread rules on tiny random Problems, against every timetable the Verifier accepts. */
class SpreadBruteForceTest {

  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(30));

  @Test
  void theSolversAndTheDiagnosisAgreeWithBruteForce() throws InterruptedException {
    int feasible = 0;
    int infeasible = 0;
    int costly = 0;
    int hardMinimums = 0;
    for (int seed = 0; seed < 100; seed++) {
      Problem problem = tiny(new Random(seed));
      if (problem.spreadRules().stream()
          .anyMatch(r -> r.isHard() && r.limits().stream().anyMatch(l -> l.minimum() > 0))) {
        hardMinimums++;
      }
      OptionalLong best = cheapest(problem, new ArrayList<>());

      SolveResult greedy = new GreedySolver().solve(problem, OPTIONS);
      if (best.isPresent()) {
        assertThat(greedy.status()).as("greedy, seed %d", seed).isEqualTo(SolveStatus.FEASIBLE);
      }
      if (greedy.timetable().isPresent()) {
        VerificationReport report = verify(problem, greedy);
        assertThat(report.violations()).as("greedy, seed %d", seed).isEmpty();
        assertThat(greedy.objective())
            .as("greedy, seed %d", seed)
            .isEqualTo(OptionalLong.of(report.softScore().total()));
      }

      SolveResult result = new CpSatSolver().solve(problem, OPTIONS);
      Diagnosis diagnosis = new CpSatDiagnoser().diagnose(problem, OPTIONS);

      if (best.isPresent()) {
        feasible++;
        costly += best.getAsLong() > 0 ? 1 : 0;
        assertThat(result.status()).as("seed %d", seed).isEqualTo(SolveStatus.OPTIMAL);
        VerificationReport report = verify(problem, result);
        assertThat(report.violations()).as("seed %d", seed).isEmpty();
        assertThat(report.softScore().total()).as("seed %d", seed).isEqualTo(best.getAsLong());
        assertThat(result.objective()).as("seed %d", seed).isEqualTo(best);
        assertThat(diagnosis.status()).as("seed %d", seed).isEqualTo(Diagnosis.Status.FEASIBLE);
      } else {
        infeasible++;
        assertThat(result.status()).as("seed %d", seed).isEqualTo(SolveStatus.INFEASIBLE);
        assertThat(diagnosis.status())
            .as("seed %d", seed)
            .isEqualTo(Diagnosis.Status.CONFLICT_FOUND);
      }
    }
    assertThat(List.of(feasible, infeasible, costly, hardMinimums))
        .allSatisfy(count -> assertThat(count).isGreaterThan(10));
  }

  private static VerificationReport verify(Problem problem, SolveResult result) {
    return TimetableVerifier.verify(problem, result.timetable().orElseThrow());
  }

  /** 3 Days of 2 periods, 2 or 3 Lessons of up to 2 Sessions, 1 to 3 rules of 1 to 3 Day sets. */
  private static Problem tiny(Random random) {
    ProblemBuilder builder =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed"),
                    List.of(new Period("P1", false), new Period("P2", false))))
            .teacher("T0")
            .teacher("T1")
            .classGroup("G0", 20)
            .classGroup("G1", 20)
            .weights(random.nextInt(3), random.nextInt(3), 0, 0);
    int lessons = 2 + random.nextInt(2);
    for (int i = 0; i < lessons; i++) {
      Integer[] lengths =
          IntStream.range(0, i < 2 ? 1 + random.nextInt(2) : 1)
              .mapToObj(k -> random.nextInt(4) == 0 ? 2 : 1)
              .toArray(Integer[]::new);
      builder.lesson("L" + i, "T" + random.nextInt(2), "G" + random.nextInt(2), lengths);
    }
    int rules = 1 + random.nextInt(3);
    for (int r = 0; r < rules; r++) {
      List<String> ids =
          IntStream.range(0, lessons)
              .filter(i -> random.nextInt(3) != 0)
              .mapToObj(i -> "L" + i)
              .toList();
      SpreadRule.Limit[] limits = new SpreadRule.Limit[1 + random.nextInt(3)];
      for (int s = 0; s < limits.length; s++) {
        Integer[] days =
            IntStream.range(0, 3).filter(d -> random.nextBoolean()).boxed().toArray(Integer[]::new);
        int minimum = random.nextInt(3);
        limits[s] = limit(minimum, minimum + random.nextInt(3), days);
      }
      if (random.nextInt(5) < 2) {
        builder.hardSpread("R" + r, ids, limits);
      } else {
        builder.softSpread("R" + r, 1 + random.nextInt(9), ids, limits);
      }
    }
    return builder.build();
  }

  /** The lowest score of the feasible timetables that extend {@code placed}. */
  private static OptionalLong cheapest(Problem problem, List<Assignment> placed) {
    if (placed.size() == problem.sessions().size()) {
      VerificationReport report = TimetableVerifier.verify(problem, new Timetable(placed));
      return report.isFeasible()
          ? OptionalLong.of(report.softScore().total())
          : OptionalLong.empty();
    }
    Session session = problem.sessions().get(placed.size());
    OptionalLong best = OptionalLong.empty();
    for (int day = 0; day < problem.timeGrid().dayCount(); day++) {
      for (int period = 0; period < problem.timeGrid().periodCount(); period++) {
        Slot start = new Slot(day, period);
        if (problem.timeGrid().fits(start, session.length())) {
          placed.add(new Assignment(session.id(), start, Optional.empty()));
          OptionalLong found = cheapest(problem, placed);
          placed.removeLast();
          if (found.isPresent() && (best.isEmpty() || found.getAsLong() < best.getAsLong())) {
            best = found;
          }
        }
      }
    }
    return best;
  }
}
