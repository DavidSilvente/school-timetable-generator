package com.schooltimetable.web;

import com.schooltimetable.engine.solver.Cancellation;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** One solve: how far it got, its cancellation and the subscribers to its events. */
class Solve {

  /** A server-sent event of a solve. */
  record Event(String name, Object data) {}

  private final Cancellation cancellation = new Cancellation();
  // Guarded by this: whether the solver has been taken up and whether it has ended.
  private boolean started;
  private boolean ended;

  // Confined to the sender, a single thread: events keep their order, a subscriber misses none and
  // gets none twice, and the solving thread never waits for a client.
  private final Executor sender;
  private final List<SseEmitter> subscribers = new ArrayList<>();
  private Event progress;
  private Event outcome;

  Solve(Executor sender) {
    this.sender = sender;
  }

  Cancellation cancellation() {
    return cancellation;
  }

  /** Whether the solver should run: not for a solve cancelled while queued. */
  synchronized boolean start() {
    started = !ended;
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

  void progress(Event event) {
    sender.execute(() -> {
      progress = event;
      List.copyOf(subscribers).forEach(subscriber -> send(subscriber, event));
    });
  }

  /** Sends the final event and completes the subscribers. */
  void finish(Event event) {
    sender.execute(() -> {
      outcome = event;
      List.copyOf(subscribers).forEach(this::sendOutcome);
    });
  }

  /** Sends the latest progress, then the later events. */
  void subscribe(SseEmitter subscriber) {
    sender.execute(() -> {
      subscribers.add(subscriber);
      if (progress != null) {
        send(subscriber, progress);
      }
      if (outcome != null && subscribers.contains(subscriber)) {
        sendOutcome(subscriber);
      }
    });
  }

  private void sendOutcome(SseEmitter subscriber) {
    send(subscriber, outcome);
    if (subscribers.remove(subscriber)) {
      subscriber.complete();
    }
  }

  private void send(SseEmitter subscriber, Event event) {
    try {
      subscriber.send(
          SseEmitter.event().name(event.name()).data(event.data(), MediaType.APPLICATION_JSON));
    } catch (IOException | IllegalStateException e) {
      // The subscriber left.
      subscribers.remove(subscriber);
      subscriber.completeWithError(e);
    }
  }
}
