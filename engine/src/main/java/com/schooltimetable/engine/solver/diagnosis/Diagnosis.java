package com.schooltimetable.engine.solver.diagnosis;

import java.util.List;
import java.util.Objects;

/**
 * Why a Problem has no solution (PRD FR-4).
 *
 * @param conflict groups of hard constraints that are infeasible by themselves; non-empty exactly
 *     for {@link Status#CONFLICT_FOUND}
 * @param minimal whether removing any one group of {@code conflict} is proved to make it feasible
 */
public record Diagnosis(Status status, List<ConflictGroup> conflict, boolean minimal) {

  public enum Status {
    /** The Problem has no solution and {@code conflict} shows why. */
    CONFLICT_FOUND,
    /** The Problem has a solution. */
    FEASIBLE,
    /** Neither is proved within the limit. */
    UNKNOWN
  }

  public Diagnosis {
    Objects.requireNonNull(status, "status");
    conflict = List.copyOf(Objects.requireNonNull(conflict, "conflict"));
    boolean found = status == Status.CONFLICT_FOUND;
    if (conflict.isEmpty() == found || (minimal && !found)) {
      throw new IllegalArgumentException(
          "a conflict, minimal or not, is present exactly for CONFLICT_FOUND: " + status);
    }
  }
}
