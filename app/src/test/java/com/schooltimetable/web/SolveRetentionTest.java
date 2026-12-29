package com.schooltimetable.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A remembered solve does not keep its Problem in memory. */
class SolveRetentionTest {

  private final CountDownLatch release = new CountDownLatch(1);
  private final AtomicBoolean hold = new AtomicBoolean();

  // A mock would keep the Problem among its recorded calls.
  private final Solver solver =
      (problem, options, listener, cancellation) -> {
        if (hold.get()) {
          try {
            release.await(20, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        }
        return SolveResult.without(SolveStatus.UNKNOWN, Duration.ZERO);
      };

  private final SolveService service = new SolveService(solver, null, null, null);

  private record Started(UUID solveId, WeakReference<Problem> problem) {}

  @AfterEach
  void stop() {
    release.countDown();
    service.shutdown();
  }

  @Test
  void aFinishedSolveReleasesItsProblem() throws Exception {
    Started finished = start();

    assertCollected(finished.problem());
    assertThat(service.find(finished.solveId())).isPresent();
  }

  @Test
  void aSolveCancelledWhileQueuedReleasesItsProblem() throws Exception {
    hold.set(true);
    start();
    Started queued = start();

    service.cancel(service.find(queued.solveId()).orElseThrow());

    assertCollected(queued.problem());
    assertThat(service.find(queued.solveId())).isPresent();
  }

  private Started start() {
    Problem problem =
        new Problem(
            new TimeGrid(List.of("L"), List.of(new Period("08:00", false))),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            SoftWeights.NONE,
            Optional.empty());
    UUID solveId =
        service.start(UUID.randomUUID(), null, problem, new SolveOptions(Duration.ofSeconds(1)));
    return new Started(solveId, new WeakReference<>(problem));
  }

  private static void assertCollected(WeakReference<?> reference) throws InterruptedException {
    for (int round = 0; round < 100 && reference.get() != null; round++) {
      System.gc();
      Thread.sleep(50);
    }
    assertThat(reference.get()).isNull();
  }
}
