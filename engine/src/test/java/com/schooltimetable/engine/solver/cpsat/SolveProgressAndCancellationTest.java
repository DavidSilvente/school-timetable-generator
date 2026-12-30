package com.schooltimetable.engine.solver.cpsat;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.sat.CpSolver;
import com.schooltimetable.engine.instances.SyntheticInstances;
import com.schooltimetable.engine.instances.SyntheticInstances.Instance;
import com.schooltimetable.engine.instances.SyntheticInstances.Size;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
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
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class SolveProgressAndCancellationTest {

  /** Far longer than any of these tests may take: only a cancellation ends them in time. */
  private static final Duration LONG = Duration.ofSeconds(60);

  private static final Duration PROMPT = Duration.ofSeconds(30);

  private final List<SolveProgress> progress = Collections.synchronizedList(new ArrayList<>());

  static List<Solver> solvers() {
    return List.of(new CpSatSolver(), new GreedySolver());
  }

  @Test
  void progressImprovesAndEndsAtTheResult() {
    Problem problem = medium().problem();

    SolveResult result =
        new CpSatSolver()
            .solve(
                problem,
                new SolveOptions(Duration.ofSeconds(3)),
                progress::add,
                new Cancellation());

    assertCounted();
    for (int i = 1; i < progress.size(); i++) {
      assertThat(progress.get(i).objective()).isLessThan(progress.get(i - 1).objective());
    }
    assertThat(result.objective()).hasValue(last().objective());
    assertValid(problem, result);
  }

  @Test
  void progressOfARegenerationEndsAtTheResult() {
    Problem problem = withReference(medium().problem(), medium().planted(), List.of());

    SolveResult result =
        new CpSatSolver()
            .solve(
                problem,
                // Only a cap: idle, it ends within 3 s, but a loaded machine needs more.
                new SolveOptions(Duration.ofSeconds(30), true),
                progress::add,
                new Cancellation());

    assertCounted();
    assertThat(result.objective()).hasValue(last().objective());
    assertValid(problem, result);
  }

  @Test
  void cancellingAtTheFirstProgressReturnsThatTimetable() {
    Problem problem = medium().problem();
    Cancellation cancellation = new Cancellation();

    SolveResult result =
        new CpSatSolver()
            .solve(problem, new SolveOptions(LONG), cancelAtFirst(cancellation), cancellation);

    assertThat(progress).hasSize(1);
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertThat(result.objective()).hasValue(last().objective());
    assertThat(result.elapsed()).isLessThan(PROMPT);
    assertValid(problem, result);
  }

  @ParameterizedTest
  @MethodSource("solvers")
  void aSolveCancelledBeforeItStartsIsUnknown(Solver solver) {
    Cancellation cancellation = new Cancellation();
    cancellation.cancel();
    cancellation.cancel();

    SolveResult result =
        solver.solve(medium().problem(), new SolveOptions(LONG), progress::add, cancellation);

    assertThat(cancellation.isCancelled()).isTrue();
    assertThat(result.status()).isEqualTo(SolveStatus.UNKNOWN);
    assertThat(result.timetable()).isEmpty();
    assertThat(progress).isEmpty();
  }

  @Test
  void cancellingARegenerationKeepsPinsAndSkipsTheSecondPhase() {
    Instance instance = medium();
    List<Assignment> planted = instance.planted().assignments();
    List<Pin> pins =
        planted.stream().limit(5).map(a -> new Pin(a.session(), a.start(), a.roomId())).toList();
    // The Reference has the pinned Sessions elsewhere, so the Pins force changes.
    List<Assignment> before = new ArrayList<>(planted);
    IntStream.range(0, pins.size())
        .forEach(i -> {
          Assignment a = planted.get(i);
          Slot other = new Slot((a.start().day() + 1) % 5, a.start().period());
          before.set(i, new Assignment(a.session(), other, a.roomId()));
        });
    Problem problem = withReference(instance.problem(), new Timetable(before), pins);
    Cancellation cancellation = new Cancellation();
    AtomicInteger runs = new AtomicInteger();
    CpSatSolver solver =
        new CpSatSolver(() -> {
          runs.incrementAndGet();
          return new CpSolver();
        });

    SolveResult result =
        solver.solve(
            problem, new SolveOptions(LONG, true), cancelAtFirst(cancellation), cancellation);

    assertThat(progress).hasSize(1);
    // Only the first phase ran: the second one would have been another CP-SAT run.
    assertThat(runs).hasValue(1);
    // The second phase would have gone on to improve on this; nothing proved it optimal.
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertThat(result.objective()).hasValue(last().objective());
    assertThat(result.elapsed()).isLessThan(PROMPT);
    for (Pin pin : pins) {
      assertThat(result.timetable().orElseThrow().assignments())
          .contains(new Assignment(pin.session(), pin.start(), pin.roomId()));
    }
    assertValid(problem, result);
  }

  @ParameterizedTest
  @MethodSource("solvers")
  void aThrowingListenerDoesNotLoseTheResult(Solver solver) {
    Problem problem = medium().problem();

    SolveResult result =
        solver.solve(
            problem,
            new SolveOptions(Duration.ofSeconds(2)),
            step -> {
              progress.add(step);
              throw new IllegalStateException("listener");
            },
            new Cancellation());

    assertThat(progress).isNotEmpty();
    assertThat(result.objective()).hasValue(last().objective());
    assertValid(problem, result);
  }

  @Test
  void cancellingFromAnotherThreadWhileCpSatRunsReturnsTheBestSoFar() throws Exception {
    // With a Reference there is no greedy start, so any progress comes from the CP-SAT search.
    Instance instance = medium();
    Problem problem = withReference(instance.problem(), instance.planted(), List.of());
    Cancellation cancellation = new Cancellation();
    CountDownLatch searching = new CountDownLatch(1);

    CompletableFuture<SolveResult> solving =
        CompletableFuture.supplyAsync(() ->
            new CpSatSolver()
                .solve(
                    problem,
                    new SolveOptions(LONG),
                    step -> {
                      progress.add(step);
                      searching.countDown();
                    },
                    cancellation));
    assertThat(searching.await(PROMPT.toSeconds(), TimeUnit.SECONDS)).isTrue();
    cancellation.cancel();
    SolveResult result = solving.get(PROMPT.toSeconds(), TimeUnit.SECONDS);

    assertThat(result.status()).isIn(SolveStatus.OPTIMAL, SolveStatus.FEASIBLE);
    assertThat(result.objective()).hasValue(last().objective());
    assertValid(problem, result);
  }

  private static Instance medium() {
    return SyntheticInstances.generate(Size.MEDIUM, 1);
  }

  private static Problem withReference(Problem p, Timetable reference, List<Pin> pins) {
    return new Problem(
        p.timeGrid(),
        p.teachers(),
        p.studentSets(),
        p.rooms(),
        p.subjects(),
        p.lessons(),
        p.blocks(),
        pins,
        p.weights(),
        Optional.of(reference));
  }

  private java.util.function.Consumer<SolveProgress> cancelAtFirst(Cancellation cancellation) {
    return step -> {
      progress.add(step);
      cancellation.cancel();
    };
  }

  private SolveProgress last() {
    return progress.get(progress.size() - 1);
  }

  private void assertCounted() {
    assertThat(progress).isNotEmpty();
    assertThat(progress)
        .extracting(SolveProgress::solutions)
        .containsExactlyElementsOf(IntStream.rangeClosed(1, progress.size()).boxed().toList());
  }

  private static void assertValid(Problem problem, SolveResult result) {
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
  }
}
