package com.schooltimetable.web;

import com.schooltimetable.engine.solver.Cancellation;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** One solve: how far it got, its cancellation and the subscribers to its events. */
class Solve {

  private static final Logger LOG = LoggerFactory.getLogger(Solve.class);

  /** A server-sent event of a solve. */
  record Event(String name, Object data) {}

  private final Cancellation cancellation = new Cancellation();
  // Guarded by this: whether the solver has been taken up and whether it has ended.
  private boolean started;
  private boolean ended;
  // Guarded by this: when the final event was decided, null until then.
  private Instant finishedAt;
  private final Clock clock;
  // Guarded by this: its place in the executor's queue. Cleared once it is taken up or cancelled,
  // because it holds the Problem.
  private Runnable task;

  // The deliveries of this solve run one after another on the sender, so events keep their order, a
  // subscriber misses none and gets none twice, and a stalled client holds up only its own solve.
  private final Executor sender;
  // Guarded by this: the last delivery queued and the progress that no delivery has taken yet.
  private CompletableFuture<Void> deliveries = CompletableFuture.completedFuture(null);
  private Event pending;
  // A departed subscriber is removed at once, without waiting for the deliveries.
  private final List<SseEmitter> subscribers = new CopyOnWriteArrayList<>();
  // Confined to the deliveries.
  private Event progress;
  private Event outcome;

  Solve(Executor sender) {
    this(sender, Clock.systemUTC());
  }

  Solve(Executor sender, Clock clock) {
    this.sender = sender;
    this.clock = clock;
  }

  synchronized void queuedAs(Runnable task) {
    this.task = task;
  }

  /** The queued task, which the solve no longer holds afterwards. */
  synchronized Runnable takeTask() {
    Runnable taken = task;
    task = null;
    return taken;
  }

  /** Whether the solve ended at or before the given instant. */
  synchronized boolean endedBy(Instant limit) {
    return finishedAt != null && !finishedAt.isAfter(limit);
  }

  Cancellation cancellation() {
    return cancellation;
  }

  /** Whether the solver should run: not for a solve cancelled while queued. */
  synchronized boolean start() {
    started = !ended;
    if (started) {
      task = null;
    }
    return started;
  }

  /** Records that the solver returned and says whether the cancellation arrived before. */
  synchronized boolean end() {
    ended = true;
    return cancellation.isCancelled();
  }

  /** Stops the solve; true when it had not started, so the caller must finish it. */
  synchronized boolean cancel() {
    if (ended) {
      return false;
    }
    cancellation.cancel();
    ended = !started;
    return ended;
  }

  /** Replaces a progress still waiting to be delivered: only the latest one matters. */
  synchronized void progress(Event event) {
    boolean queued = pending != null;
    pending = event;
    if (!queued) {
      deliver(() -> {
        progress = takePending();
        subscribers.forEach(subscriber -> send(subscriber, progress));
      });
    }
  }

  /** Sends the final event and completes the subscribers. */
  synchronized void finish(Event event) {
    finishedAt = clock.instant();
    deliver(() -> {
      outcome = event;
      subscribers.forEach(this::sendOutcome);
    });
  }

  /** Sends the latest progress, then the later events. */
  synchronized void subscribe(SseEmitter subscriber) {
    AtomicBoolean left = new AtomicBoolean();
    Runnable departed =
        () -> {
          left.set(true);
          depart(subscriber);
        };
    subscriber.onCompletion(departed);
    subscriber.onTimeout(departed);
    subscriber.onError(error -> departed.run());
    deliver(() -> {
      if (left.get()) {
        return;
      }
      subscribers.add(subscriber);
      if (progress != null) {
        send(subscriber, progress);
      }
      if (outcome != null && subscribers.contains(subscriber)) {
        sendOutcome(subscriber);
      }
    });
  }

  private synchronized void depart(SseEmitter subscriber) {
    subscribers.remove(subscriber);
    // Again after a subscription still queued, which would add it back.
    deliver(() -> subscribers.remove(subscriber));
  }

  private synchronized Event takePending() {
    Event event = pending;
    pending = null;
    return event;
  }

  private synchronized void deliver(Runnable delivery) {
    deliveries =
        deliveries
            .thenRunAsync(delivery, sender)
            .exceptionally(error -> {
              LOG.error("Delivering a solve event failed", error);
              return null;
            });
  }

  private void sendOutcome(SseEmitter subscriber) {
    send(subscriber, outcome);
    if (subscribers.remove(subscriber)) {
      quietly(subscriber::complete);
    }
  }

  private void send(SseEmitter subscriber, Event event) {
    try {
      subscriber.send(
          SseEmitter.event().name(event.name()).data(event.data(), MediaType.APPLICATION_JSON));
    } catch (IOException | RuntimeException e) {
      // The subscriber left or cannot be written to; the others still get the event.
      subscribers.remove(subscriber);
      quietly(() -> subscriber.completeWithError(e));
    }
  }

  private void quietly(Runnable completion) {
    try {
      completion.run();
    } catch (RuntimeException e) {
      LOG.warn("Completing a solve subscriber failed", e);
    }
  }
}
