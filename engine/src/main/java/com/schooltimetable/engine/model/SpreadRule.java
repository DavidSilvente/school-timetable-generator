package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Bounds on the Sessions of a group of Lessons that start on each of some Day sets. Without a
 * weight the rule is hard (H13); with one, each unit of deviation costs the weight (S2).
 */
public record SpreadRule(
    String id, List<String> lessonIds, List<Limit> limits, OptionalInt weight) {

  /** The Sessions starting on one of the {@code days} number between the two bounds. */
  public record Limit(Set<Integer> days, int minimum, int maximum) {
    public Limit {
      days = Set.copyOf(Objects.requireNonNull(days, "days"));
      if (minimum < 0 || maximum < 0) {
        throw new IllegalArgumentException(
            "Spread rule: negative bound: " + minimum + ", " + maximum);
      }
    }

    /** How far {@code count} Sessions are outside the bounds. */
    public long deviation(long count) {
      return Math.max(0, minimum - count) + Math.max(0, count - maximum);
    }
  }

  public SpreadRule {
    Objects.requireNonNull(id, "id");
    lessonIds = List.copyOf(Objects.requireNonNull(lessonIds, "lessonIds"));
    limits = List.copyOf(Objects.requireNonNull(limits, "limits"));
    Objects.requireNonNull(weight, "weight");
    if (weight.isPresent() && weight.getAsInt() <= 0) {
      throw new IllegalArgumentException(
          "Spread rule " + id + ": weight must be positive: " + weight.getAsInt());
    }
  }

  public boolean isHard() {
    return weight.isEmpty();
  }
}
