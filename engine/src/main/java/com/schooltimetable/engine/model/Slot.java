package com.schooltimetable.engine.model;

import java.util.Comparator;

/** One Day and one Period of the Time grid, both zero-based positions. */
public record Slot(int day, int period) implements Comparable<Slot> {

  private static final Comparator<Slot> ORDER =
      Comparator.comparingInt(Slot::day).thenComparingInt(Slot::period);

  @Override
  public int compareTo(Slot other) {
    return ORDER.compare(this, other);
  }

  @Override
  public String toString() {
    return "(" + day + "," + period + ")";
  }
}
