package com.schooltimetable.engine.solver.cpsat;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.schooltimetable.engine.instances.SyntheticInstances;
import com.schooltimetable.engine.instances.SyntheticInstances.Size;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.solver.Cancellation;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveProgress;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The {@link ModelVariant#LNS} search. The plain run of these tests stops at its first solution, so
 * that the neighbourhood search has something to prove.
 */
class LargeNeighbourhoodSearchTest {

  static {
    Loader.loadNativeLibraries();
  }

  private static final int CASES = 15;
  private static final int TINY_CASES = 30;

  /** Long enough to leave time after the plain run: these small Problems end far sooner. */
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(30));

  /** The CP-SAT solvers of one solve, in order. */
  private final List<CpSolver> runs = new ArrayList<>();

  private final List<SolveProgress> progress = new ArrayList<>();

  /** The objective of the best Timetable when the first step was about to start. */
  private long plainObjective;

  @Test
  void theSearchProvesTheOptimumOfTheProductionModel() {
    int searched = 0;
    for (long seed = 0; seed < CASES; seed++) {
      searched += agree(ModelVariantsTest.repeatedSessions(new Random(seed)), "repeated " + seed);
      searched +=
          agree(
              CpSatSolverPropertyTest.randomMultiRoleProblem(new Random(seed)),
              "multi-role " + seed);
      searched +=
          agree(TeacherLimitsAgreementTest.randomProblem(new Random(seed)), "limits " + seed);
    }
    for (long seed = 0; seed < TINY_CASES; seed++) {
      searched += agree(SpreadBruteForceTest.tiny(new Random(seed)), "tiny " + seed);
    }
    assertThat(searched).isGreaterThan(10);
  }

  /** Returns 1 when the neighbourhood search ran. */
  private int agree(Problem problem, String label) {
    runs.clear();
    progress.clear();
    SolveResult base = new CpSatSolver().solve(problem, OPTIONS);

    SolveResult result = searching().solve(problem, OPTIONS, progress::add, new Cancellation());

    assertThat(result.status()).as(label).isEqualTo(base.status());
    assertThat(result.objective()).as(label).isEqualTo(base.objective());
    if (result.timetable().isPresent()) {
      assertValid(problem, result, label);
      if (runs.size() > 1) {
        assertThat(result.objective().getAsLong()).as(label).isLessThanOrEqualTo(plainObjective);
      }
    }
    return runs.size() > 1 ? 1 : 0;
  }

  @Test
  void theSearchImprovesOnThePlainRunAndReportsEachImprovementOnce() {
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();
    CpSatSolver solver = searching(cancellation, 4, false);

    SolveResult result = solver.solve(problem, OPTIONS, progress::add, cancellation);

    assertThat(result.objective().getAsLong()).isLessThan(plainObjective);
    assertThat(result.objective()).hasValue(progress.getLast().objective());
    for (int i = 1; i < progress.size(); i++) {
      assertThat(progress.get(i).objective()).isLessThan(progress.get(i - 1).objective());
    }
    assertValid(problem, result, "medium");
  }

  @Test
  void stepsThatProveNothingNeverEndOptimal() {
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();
    // Every run stops at its first solution, also the steps that free every Session.
    CpSatSolver solver = searching(cancellation, 12, true);

    SolveResult result = solver.solve(problem, OPTIONS, progress::add, cancellation);

    assertThat(runs).hasSize(12);
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertValid(problem, result, "medium");
  }

  @Test
  void cancellingInsideAStepReturnsTheBestSoFar() {
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();
    List<Integer> runsAtCancel = new ArrayList<>();

    SolveResult result =
        searching()
            .solve(
                problem,
                OPTIONS,
                step -> {
                  progress.add(step);
                  if (runs.size() > 1) {
                    runsAtCancel.add(runs.size());
                    cancellation.cancel();
                  }
                },
                cancellation);

    // One improvement reported by a step, and no step after it.
    assertThat(runsAtCancel).containsExactly(runs.size());
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertThat(result.objective()).hasValue(progress.getLast().objective());
    assertValid(problem, result, "medium");
  }

  @Test
  void thePlainRunKeepsAThirdOfTheLimitAndAtLeast15Seconds() {
    Problem problem = ModelVariantsTest.repeatedSessions(new Random(1));

    searching().solve(problem, new SolveOptions(Duration.ofSeconds(90)));

    assertThat(runs.size()).isGreaterThan(1);
    assertThat(maxSeconds(0)).isEqualTo(30);
    assertThat(runs.subList(1, runs.size()))
        .allSatisfy(step -> assertThat(step.getParameters().getMaxTimeInSeconds()).isEqualTo(5));

    runs.clear();
    searching().solve(problem, OPTIONS);

    assertThat(maxSeconds(0)).isEqualTo(15);
  }

  @Test
  void aLimitOf15SecondsOrLessNeverSearchesNeighbourhoods() {
    Problem problem = ModelVariantsTest.repeatedSessions(new Random(1));

    SolveResult result = searching().solve(problem, new SolveOptions(Duration.ofSeconds(15)));

    assertThat(runs).hasSize(1);
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    // What is left of the limit, as without the variant.
    assertThat(maxSeconds(0)).isGreaterThan(10).isLessThanOrEqualTo(15);
  }

  @Test
  void aPlainRunWithoutASolutionLeavesTheSearchTheGreedyTimetable() {
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();

    SolveResult result =
        withoutPlainSolution(cancellation, 4, new GreedySolver())
            .solve(problem, OPTIONS, progress::add, cancellation);

    // The greedy Timetable, and then what the steps found around it.
    assertThat(progress.size()).isGreaterThan(1);
    assertThat(result.objective()).hasValue(progress.getLast().objective());
    assertThat(maxSeconds(1)).isEqualTo(5);
    assertValid(problem, result, "medium");
  }

  @Test
  void aPlainRunWithoutAnyTimetableStartsOverOnTheRestOfTheLimit() {
    Problem problem = ModelVariantsTest.repeatedSessions(new Random(1));
    Solver none =
        (p, options, listener, cancellation) ->
            SolveResult.without(SolveStatus.UNKNOWN, Duration.ZERO);

    SolveResult result =
        withoutPlainSolution(new Cancellation(), Integer.MAX_VALUE, none).solve(problem, OPTIONS);

    assertThat(runs).hasSize(2);
    assertThat(maxSeconds(1)).isGreaterThan(15);
    assertThat(result.status()).isEqualTo(SolveStatus.OPTIMAL);
  }

  /** The first run stops before it searches. Cancels when run number {@code last} is created. */
  private CpSatSolver withoutPlainSolution(Cancellation cancellation, int last, Solver greedy) {
    return new CpSatSolver(
        () -> {
          CpSolver solver = new CpSolver();
          solver.getParameters().setStopAfterPresolve(runs.isEmpty());
          runs.add(solver);
          if (runs.size() == last) {
            cancellation.cancel();
          }
          return solver;
        },
        greedy,
        Set.of(ModelVariant.LNS));
  }

  private double maxSeconds(int run) {
    return runs.get(run).getParameters().getMaxTimeInSeconds();
  }

  private static Problem medium() {
    return SyntheticInstances.generate(Size.MEDIUM, 1).problem();
  }

  private CpSatSolver searching() {
    return searching(new Cancellation(), Integer.MAX_VALUE, false);
  }

  /**
   * Cancels when run number {@code last} is created.
   *
   * @param stopAll whether the steps too stop at their first solution, and so prove nothing
   */
  private CpSatSolver searching(Cancellation cancellation, int last, boolean stopAll) {
    return new CpSatSolver(
        () -> {
          CpSolver solver = new CpSolver();
          if (runs.isEmpty() || stopAll) {
            solver.getParameters().setStopAfterFirstSolution(true);
          }
          if (runs.size() == 1) {
            plainObjective = progress.isEmpty() ? Long.MAX_VALUE : progress.getLast().objective();
          }
          runs.add(solver);
          if (runs.size() == last) {
            cancellation.cancel();
          }
          return solver;
        },
        Set.of(ModelVariant.LNS));
  }

  private static void assertValid(Problem problem, SolveResult result, String label) {
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).as(label).isEmpty();
    assertThat(result.objective()).as(label).hasValue(report.softScore().total());
  }
}
