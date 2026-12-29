package com.schooltimetable.engine.solver;

import com.schooltimetable.engine.model.Timetable;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The best complete Timetable of one solve, ordered by (changes, objective), reporting each
 * improvement to the listener. Nothing is taken after a cancellation, so the Timetable kept is
 * always the one last reported. For the solver implementations.
 */
public final class BestSoFar {

  private static final System.Logger LOG = System.getLogger(BestSoFar.class.getName());

  private final Consumer<SolveProgress> listener;
  private final Cancellation cancellation;
  private final long started = System.nanoTime();
  private Timetable timetable;
  private long changes;
  private long objective;
  private int solutions;

  public BestSoFar(Consumer<SolveProgress> listener, Cancellation cancellation) {
    this.listener = listener;
    this.cancellation = cancellation;
  }

  /**
   * Takes a complete Timetable if it improves on the best and the solve is not cancelled.
   *
   * @param changes the changed Sessions when they are minimized first, otherwise 0
   * @param found built only when it is an improvement
   */
  public synchronized void offer(long changes, long objective, Supplier<Timetable> found) {
    boolean improves =
        timetable == null
            || changes < this.changes
            || (changes == this.changes && objective < this.objective);
    if (!improves || cancellation.isCancelled()) {
      return;
    }
    timetable = found.get();
    this.changes = changes;
    this.objective = objective;
    solutions++;
    try {
      listener.accept(new SolveProgress(objective, solutions, elapsed()));
    } catch (RuntimeException e) {
      LOG.log(Level.WARNING, "The progress listener failed", e);
    }
  }

  /**
   * The result of the solve, given what the search returned: that same result, unless the best
   * Timetable is another one (a better greedy start, an earlier phase, or a cancellation).
   */
  public synchronized SolveResult result(SolveResult search) {
    // An INFEASIBLE proof is kept: it would contradict a found Timetable and must surface.
    if (search.status() == SolveStatus.INFEASIBLE) {
      return search;
    }
    if (timetable == null) {
      // A search may return a Timetable it never offered.
      return cancellation.isCancelled()
          ? SolveResult.without(SolveStatus.UNKNOWN, search.elapsed())
          : search;
    }
    boolean same = search.objective().equals(OptionalLong.of(objective));
    if (same && !cancellation.isCancelled()) {
      return search;
    }
    SolveStatus status =
        same && search.status() == SolveStatus.OPTIMAL ? SolveStatus.OPTIMAL : SolveStatus.FEASIBLE;
    return new SolveResult(
        status, Optional.of(timetable), OptionalLong.of(objective), search.elapsed());
  }

  public synchronized Optional<Timetable> timetable() {
    return Optional.ofNullable(timetable);
  }

  public Duration elapsed() {
    return Duration.ofNanos(System.nanoTime() - started);
  }
}
