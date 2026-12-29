package com.schooltimetable.engine.solver;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A thread-safe request to stop a solve; once cancelled it stays cancelled. */
public final class Cancellation {

  /** A registered action; closing it unregisters the action. */
  public interface Registration extends AutoCloseable {
    @Override
    void close();
  }

  private final List<Runnable> actions = new ArrayList<>();
  private boolean cancelled;

  /** May be called from any thread, any number of times. */
  public void cancel() {
    List<Runnable> due;
    synchronized (this) {
      cancelled = true;
      due = List.copyOf(actions);
      actions.clear();
    }
    due.forEach(Runnable::run);
  }

  public synchronized boolean isCancelled() {
    return cancelled;
  }

  /**
   * Runs {@code action} once when cancelled: on the cancelling thread, or at once on this one if
   * already cancelled.
   */
  public Registration onCancel(Runnable action) {
    Objects.requireNonNull(action, "action");
    boolean now;
    synchronized (this) {
      now = cancelled;
      if (!now) {
        actions.add(action);
      }
    }
    if (now) {
      action.run();
    }
    return () -> {
      synchronized (this) {
        actions.remove(action);
      }
    };
  }
}
