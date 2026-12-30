package com.schooltimetable.engine.model;

import java.util.Objects;
import java.util.OptionalInt;

/**
 * A maximum on the week of a Teacher. A limit without a weight is hard; a soft one costs its weight
 * for each busy Day, or busy Period of a Day, above the maximum.
 */
public record TeacherLimit(Kind kind, int maximum, OptionalInt weight) {

  public enum Kind {
    /** Busy Days: those in which the Teacher teaches in any Period. */
    DAYS,
    /** Busy Periods of each Day. */
    PERIODS_PER_DAY
  }

  public TeacherLimit {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(weight, "weight");
    if (maximum < 0) {
      throw new IllegalArgumentException("Teacher limit: maximum must not be negative: " + maximum);
    }
    if (weight.isPresent() && weight.getAsInt() <= 0) {
      throw new IllegalArgumentException(
          "Teacher limit: weight must be positive: " + weight.getAsInt());
    }
  }

  public static TeacherLimit hard(Kind kind, int maximum) {
    return new TeacherLimit(kind, maximum, OptionalInt.empty());
  }

  public static TeacherLimit soft(Kind kind, int maximum, int weight) {
    return new TeacherLimit(kind, maximum, OptionalInt.of(weight));
  }

  public boolean isHard() {
    return weight.isEmpty();
  }

  /** How far {@code busy} is above the maximum. */
  public int excess(int busy) {
    return Math.max(0, busy - maximum);
  }
}
