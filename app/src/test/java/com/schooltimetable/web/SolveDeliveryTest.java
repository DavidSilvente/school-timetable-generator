package com.schooltimetable.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveProgress;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** How the events of a solve reach subscribers that fail, leave or stall. */
class SolveDeliveryTest {

  private final ExecutorService sender = Executors.newSingleThreadExecutor();
  private final CountDownLatch release = new CountDownLatch(1);

  @AfterEach
  void stop() {
    release.countDown();
    sender.shutdownNow();
  }

  @Test
  void aSubscriberFailingWithAnyRuntimeExceptionDoesNotAffectTheOthers() throws Exception {
    Solve solve = new Solve(sender);
    Recorder broken =
        new Recorder() {
          @Override
          public void send(SseEventBuilder event) {
            throw new IllegalArgumentException("broken");
          }
        };
    Recorder other = new Recorder();
    solve.subscribe(broken);
    solve.subscribe(other);

    solve.progress(progress("p1"));
    solve.finish(finished());

    other.awaitEnd();
    assertThat(other.received).containsExactly("p1", "done");
  }

  static Stream<Recorder> subscribersFailingOnCompletion() {
    return Stream.of(
        new Recorder() {
          @Override
          public void complete() {
            throw new IllegalStateException("broken complete");
          }
        },
        new Recorder() {
          @Override
          public void send(SseEventBuilder event) {
            throw new IllegalStateException("gone");
          }

          @Override
          public void completeWithError(Throwable error) {
            throw new IllegalStateException("broken completeWithError");
          }
        });
  }

  @ParameterizedTest
  @MethodSource("subscribersFailingOnCompletion")
  void aSubscriberFailingOnCompleteDoesNotAffectTheOthers(Recorder broken) {
    Solve solve = new Solve(sender);
    Recorder other = new Recorder();
    solve.subscribe(broken);
    solve.subscribe(other);

    solve.progress(progress("p1"));
    solve.finish(finished());

    other.awaitEnd();
    assertThat(other.received).containsExactly("p1", "done");
  }

  static Stream<BiConsumer<Departing, Throwable>> departures() {
    return Stream.of(
        (client, error) -> client.completion.run(),
        (client, error) -> client.timeout.run(),
        (client, error) -> client.error.accept(error));
  }

  @ParameterizedTest
  @MethodSource("departures")
  void aDepartedSubscriberGetsNothingMore(BiConsumer<Departing, Throwable> departure)
      throws Exception {
    Solve solve = new Solve(sender);
    Departing departed = new Departing();
    Recorder witness = new Recorder();
    solve.subscribe(departed);
    solve.subscribe(witness);

    departure.accept(departed, new IOException("gone"));
    solve.progress(progress("p1"));
    solve.finish(finished());

    witness.awaitEnd();
    assertThat(departed.received).isEmpty();
  }

  @Test
  void aSubscriberThatLeavesBeforeItsSubscriptionRunsGetsNothing() throws Exception {
    Solve solve = new Solve(sender);
    Stalling stalled = new Stalling();
    Departing departed = new Departing();
    solve.subscribe(stalled);
    solve.progress(progress("p1"));
    stalled.awaitStall();
    solve.subscribe(departed);

    departed.completion.run();
    release.countDown();
    stalled.awaitReceived(1);
    solve.finish(finished());

    stalled.awaitEnd();
    assertThat(departed.received).isEmpty();
  }

  @Test
  void onlyTheLatestUndeliveredProgressIsKeptAndTheFinalEventFollowsIt() throws Exception {
    Solve solve = new Solve(sender);
    Stalling stalled = new Stalling();
    solve.subscribe(stalled);
    solve.progress(progress("p1"));
    stalled.awaitStall();

    for (int i = 2; i <= 10; i++) {
      solve.progress(progress("p" + i));
    }
    solve.finish(finished());
    release.countDown();

    stalled.awaitEnd();
    assertThat(stalled.received).containsExactly("p1", "p10", "done");
  }

  @Test
  void aStalledSubscriberOfOneSolveDoesNotDelayAnother() throws Exception {
    CountDownLatch subscribed = new CountDownLatch(1);
    Solver solver =
        (problem, options, listener, cancellation) -> {
          await(subscribed);
          listener.accept(new SolveProgress(0, 1, Duration.ZERO));
          return SolveResult.without(SolveStatus.UNKNOWN, Duration.ZERO);
        };
    SolveService service = new SolveService(solver, null, null, null);
    try {
      Stalling stalled = new Stalling();
      service.find(start(service)).orElseThrow().subscribe(stalled);
      subscribed.countDown();
      stalled.awaitStall();

      Recorder other = new Recorder();
      service.find(start(service)).orElseThrow().subscribe(other);

      other.awaitEnd();
    } finally {
      release.countDown();
      service.shutdown();
    }
  }

  private static UUID start(SolveService service) {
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
    return service.start(UUID.randomUUID(), null, problem, new SolveOptions(Duration.ofSeconds(1)));
  }

  private static Solve.Event progress(String data) {
    return new Solve.Event("progress", data);
  }

  private static Solve.Event finished() {
    return new Solve.Event("finished", "done");
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Records the data of the events it is sent. */
  static class Recorder extends SseEmitter {
    final List<Object> received = new CopyOnWriteArrayList<>();
    private final CountDownLatch completed = new CountDownLatch(1);

    @Override
    public void send(SseEventBuilder event) throws IOException {
      event.build().stream()
          .filter(part -> MediaType.APPLICATION_JSON.equals(part.getMediaType()))
          .forEach(part -> received.add(part.getData()));
    }

    @Override
    public void complete() {
      completed.countDown();
    }

    void awaitEnd() {
      await(completed);
    }

    void awaitReceived(int count) throws InterruptedException {
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (received.size() < count && System.nanoTime() < deadline) {
        Thread.sleep(5);
      }
      assertThat(received).hasSizeGreaterThanOrEqualTo(count);
    }
  }

  /** A client that stops reading: its first send blocks until the test releases it. */
  private class Stalling extends Recorder {
    private final CountDownLatch stall = new CountDownLatch(1);

    @Override
    public void send(SseEventBuilder event) throws IOException {
      stall.countDown();
      await(release);
      super.send(event);
    }

    void awaitStall() {
      await(stall);
    }
  }

  /** Captures the callbacks the container runs when the client is gone. */
  static class Departing extends Recorder {
    Runnable completion;
    Runnable timeout;
    Consumer<Throwable> error;

    @Override
    public synchronized void onCompletion(Runnable callback) {
      completion = callback;
    }

    @Override
    public synchronized void onTimeout(Runnable callback) {
      timeout = callback;
    }

    @Override
    public synchronized void onError(Consumer<Throwable> callback) {
      error = callback;
    }
  }
}
