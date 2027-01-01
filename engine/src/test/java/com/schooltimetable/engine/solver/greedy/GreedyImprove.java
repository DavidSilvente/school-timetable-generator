package com.schooltimetable.engine.solver.greedy;

import com.schooltimetable.engine.solver.Solver;
import java.util.function.UnaryOperator;

/** Greedy followed by {@link Improvement}, which production cannot ask for. */
public final class GreedyImprove {

  private GreedyImprove() {}

  public static Solver solver() {
    return new GreedySolver(System::nanoTime, UnaryOperator.identity(), true);
  }
}
