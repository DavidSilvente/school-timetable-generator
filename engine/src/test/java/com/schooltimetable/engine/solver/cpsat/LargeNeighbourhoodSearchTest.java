package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.instances.SyntheticInstances;
import com.schooltimetable.engine.instances.SyntheticInstances.Size;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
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
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * The neighbourhood search that follows the plain run. The plain run of these tests stops at its
 * first solution, so that the neighbourhood search has something to prove.
 */
class LargeNeighbourhoodSearchTest {

  static {
    Loader.loadNativeLibraries();
  }

  private static final int CASES = 15;
  private static final int TINY_CASES = 30;

  /** Long enough to leave time after the plain run: these small Problems end far sooner. */
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(30));

  private static final Solver NO_GREEDY =
      (problem, options, listener, cancellation) ->
          SolveResult.without(SolveStatus.UNKNOWN, Duration.ZERO);

  /** The delays of the alarms set, and how many of them were closed. */
  private final List<Duration> delays = new ArrayList<>();

  private final AtomicInteger closed = new AtomicInteger();

  /** The CP-SAT solvers of one solve, in order. */
  private final List<CpSolver> runs = new ArrayList<>();

  private final List<SolveProgress> progress = new ArrayList<>();

  /** The objective of the best Timetable when the first step was about to start. */
  private long plainObjective;

  @Test
  void theSearchProvesTheOptimumOfThePlainRun() {
    int searched = 0;
    for (long seed = 0; seed < CASES; seed++) {
      searched += agree(repeatedSessions(new Random(seed)), "repeated " + seed);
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
    SolveResult base =
        new CpSatSolver(CpSolver::new, new GreedySolver(), false).solve(problem, OPTIONS);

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
    // Greedy finds a Timetable for it, so the plain run ends at its part.
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();

    searching(cancellation, 3, false)
        .solve(problem, new SolveOptions(Duration.ofSeconds(90)), progress::add, cancellation);

    assertThat(maxSeconds(0)).isEqualTo(30);
    assertThat(runs.subList(1, runs.size()))
        .isNotEmpty()
        .allSatisfy(step -> assertThat(step.getParameters().getMaxTimeInSeconds()).isEqualTo(5));

    runs.clear();
    Cancellation second = new Cancellation();
    searching(second, 3, false).solve(problem, OPTIONS, progress::add, second);

    assertThat(maxSeconds(0)).isEqualTo(15);
  }

  @Test
  void aLimitOf15SecondsOrLessNeverSearchesNeighbourhoods() {
    Problem problem = repeatedSessions(new Random(1));

    SolveResult result = searching().solve(problem, new SolveOptions(Duration.ofSeconds(15)));

    assertThat(runs).hasSize(1);
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    // What is left of the limit, as without the search.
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
  void aPlainRunWithoutAnyTimetableIsNotStartedOver() {
    Problem problem = repeatedSessions(new Random(1));

    SolveResult result =
        withoutPlainSolution(new Cancellation(), Integer.MAX_VALUE, NO_GREEDY)
            .solve(problem, OPTIONS);

    assertThat(runs).hasSize(1);
    assertThat(maxSeconds(0)).isGreaterThan(15);
    assertThat(result.status()).isEqualTo(SolveStatus.UNKNOWN);
  }

  @Test
  void aProofOfInfeasibilityIsNotCutAtThePartOfThePlainRun() {
    // Two Sessions of one Teacher and one Slot.
    Problem problem =
        problem()
            .grid(new TimeGrid(List.of("Mon"), List.of(new Period("P1", false))))
            .teacher("T")
            .classGroup("G", 20)
            .lesson("L", "T", "G", 1, 1)
            .build();

    SolveResult result = alarmed(alarm(Runnable::run)).solve(problem, OPTIONS);

    assertThat(result.status()).isEqualTo(SolveStatus.INFEASIBLE);
    assertThat(runs).hasSize(1);
    assertThat(maxSeconds(0)).isGreaterThan(15);
    assertThat(delays).containsExactly(Duration.ofSeconds(15));
    assertThat(closed).hasValue(1);
  }

  @Test
  void withoutATimetableAtItsPartThePlainRunEndsAtTheFirstOne() {
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();

    // The part is over before the run has found anything.
    SolveResult result =
        alarmed(alarm(Runnable::run), cancellation, 3)
            .solve(problem, OPTIONS, progress::add, cancellation);

    // It ended before the limit, with a Timetable for the steps to start from.
    assertThat(runs).hasSize(3);
    assertThat(maxSeconds(1)).isEqualTo(5);
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertValid(problem, result, "medium");
  }

  @Test
  void withATimetableThePlainRunEndsAtItsPart() {
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();
    CountDownLatch found = new CountDownLatch(1);
    List<Thread> ringing = new ArrayList<>();
    // The part ends on another thread, once there is a Timetable.
    CpSatSolver.Alarm onFirst =
        alarm(end ->
            ringing.add(
                Thread.ofVirtual()
                    .start(() -> {
                      try {
                        found.await();
                      } catch (InterruptedException e) {
                        throw new AssertionError(e);
                      }
                      end.run();
                    })));

    SolveResult result =
        alarmed(onFirst, cancellation, 3)
            .solve(
                problem,
                OPTIONS,
                step -> {
                  progress.add(step);
                  found.countDown();
                },
                cancellation);

    assertThat(ringing).hasSize(1);
    assertThat(runs).hasSize(3);
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertValid(problem, result, "medium");
  }

  @Test
  void aWarmStartLeavesThePlainRunItsPartAndNoAlarm() {
    Problem problem = medium();
    Cancellation cancellation = new Cancellation();

    new CpSatSolver(firstSolutionRuns(cancellation, 2), new GreedySolver(), true, alarm(end -> {}))
        .solve(problem, OPTIONS, progress::add, cancellation);

    assertThat(maxSeconds(0)).isEqualTo(15);
    assertThat(delays).isEmpty();
  }

  @Test
  void theAlarmRingsOnceItsDelayHasPassed() throws InterruptedException {
    CountDownLatch rung = new CountDownLatch(1);

    try (var _ = CpSatSolver.after(Duration.ofNanos(1), rung::countDown)) {
      assertThat(rung.await(30, TimeUnit.SECONDS)).isTrue();
    }
  }

  @Test
  void aClosedAlarmNeverRingsAndLeavesNoThreadBehind() {
    AtomicInteger rung = new AtomicInteger();
    Set<Thread> before = Thread.getAllStackTraces().keySet();

    var alarm = CpSatSolver.after(Duration.ofHours(1), rung::incrementAndGet);
    Set<Thread> started = new HashSet<>(Thread.getAllStackTraces().keySet());
    started.removeAll(before);
    alarm.close();

    assertThat(rung).hasValue(0);
    assertThat(started).allSatisfy(thread -> assertThat(thread.isAlive()).isFalse());
  }

  /** An alarm that records its delay and hands its action to {@code ring}. */
  private CpSatSolver.Alarm alarm(Consumer<Runnable> ring) {
    return (delay, action) -> {
      delays.add(delay);
      ring.accept(action);
      return closed::incrementAndGet;
    };
  }

  private CpSatSolver alarmed(CpSatSolver.Alarm alarm) {
    return alarmed(alarm, new Cancellation(), Integer.MAX_VALUE);
  }

  /** Without a warm start, and cancels when run number {@code last} is created. */
  private CpSatSolver alarmed(CpSatSolver.Alarm alarm, Cancellation cancellation, int last) {
    return new CpSatSolver(
        () -> {
          CpSolver solver = new CpSolver();
          runs.add(solver);
          if (runs.size() == last) {
            cancellation.cancel();
          }
          return solver;
        },
        NO_GREEDY,
        true,
        alarm);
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
        true);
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
    return new CpSatSolver(firstSolutionRuns(cancellation, last, stopAll));
  }

  private Supplier<CpSolver> firstSolutionRuns(Cancellation cancellation, int last) {
    return firstSolutionRuns(cancellation, last, false);
  }

  private Supplier<CpSolver> firstSolutionRuns(
      Cancellation cancellation, int last, boolean stopAll) {
    return () -> {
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
    };
  }

  /**
   * 3 Days of 3 periods with Lessons of several equal Sessions, two of them in a Simultaneous
   * block, spread rules, and at times a Pin or a Reference on some of those Sessions.
   */
  static Problem repeatedSessions(Random random) {
    ProblemBuilder builder =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed"),
                    List.of(
                        new Period("P1", false), new Period("P2", false), new Period("P3", false))))
            .classGroup("G", 20)
            .subgroup("fr", 10, "G", "language")
            .subgroup("de", 10, "G", "language")
            .classGroup("H", 20)
            .weights(random.nextInt(3), random.nextInt(3), random.nextInt(3), random.nextInt(3));
    for (String id : List.of("T0", "T1", "T2")) {
      Set<Slot> undesired = new HashSet<>();
      for (int i = 0; i < random.nextInt(4); i++) {
        undesired.add(new Slot(random.nextInt(3), random.nextInt(3)));
      }
      builder.teacher(new Teacher(id, id, Set.of(), undesired, List.of(), List.of()));
    }
    builder
        .lesson("FR", "T0", "fr", 1, 1)
        .lesson("DE", "T1", "de", 1, 1)
        .block("B", "FR", "DE")
        .lesson("L", "T" + random.nextInt(3), "G", 1, 1, 1)
        .lesson("M", "T" + random.nextInt(3), "H", 2, 1, 1);
    // At times more Sessions than the Class group or the Teacher can take.
    if (random.nextBoolean()) {
      builder.lesson("N", "T" + random.nextInt(3), "H", 1, 1, 1);
    }
    for (int r = 0; r < 3; r++) {
      int minimum = random.nextInt(2);
      SpreadRule.Limit limit = twoDays(random, minimum);
      List<String> lessons = List.of(List.of("FR", "L", "M").get(r));
      if (random.nextInt(4) == 0) {
        builder.hardSpread("R" + r, lessons, limit);
      } else {
        builder.softSpread("R" + r, 1 + random.nextInt(5), lessons, limit);
      }
    }
    if (random.nextBoolean()) {
      builder.pin("L", random.nextInt(3), random.nextInt(3), random.nextInt(3));
    }
    List<Assignment> reference = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      if (random.nextBoolean()) {
        reference.add(at("L", i, random.nextInt(3), random.nextInt(3)));
      }
    }
    return builder.reference(reference.toArray(Assignment[]::new)).build();
  }

  /** At least {@code minimum} Sessions, and at most one more, on one or two of the three Days. */
  private static SpreadRule.Limit twoDays(Random random, int minimum) {
    int first = random.nextInt(3);
    int second = random.nextInt(3);
    Set<Integer> days = new HashSet<>(List.of(first, second));
    return new SpreadRule.Limit(days, minimum, minimum + random.nextInt(2));
  }

  private static void assertValid(Problem problem, SolveResult result, String label) {
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).as(label).isEmpty();
    assertThat(result.objective()).as(label).hasValue(report.softScore().total());
  }
}
