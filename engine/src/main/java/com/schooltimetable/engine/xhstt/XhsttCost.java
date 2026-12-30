package com.schooltimetable.engine.xhstt;

import java.util.List;

/**
 * The XHSTT cost of a solution.
 *
 * @param constraints every constraint of the instance, in file order, violated or not
 */
public record XhsttCost(long infeasibility, long objective, List<ConstraintCost> constraints) {

  public XhsttCost {
    constraints = List.copyOf(constraints);
  }

  /**
   * The cost of one constraint.
   *
   * @param type the XHSTT element name, such as {@code SpreadEventsConstraint}
   * @param deviation summed over the points of application
   */
  public record ConstraintCost(
      String id, String type, boolean required, long deviation, long cost) {}
}
