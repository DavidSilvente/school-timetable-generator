package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Undesired slots with their own weight: each occupied one costs {@code weight} (S3). */
public record UndesiredSet(Set<Slot> slots, int weight) {
  public UndesiredSet {
    slots = Set.copyOf(Objects.requireNonNull(slots, "slots"));
    if (weight <= 0) {
      throw new IllegalArgumentException("Undesired set: weight must be positive: " + weight);
    }
  }

  /** The sum of the weights of the sets holding the Slot. */
  static long weightAt(List<UndesiredSet> sets, Slot slot) {
    return sets.stream()
        .filter(set -> set.slots().contains(slot))
        .mapToLong(UndesiredSet::weight)
        .sum();
  }
}
