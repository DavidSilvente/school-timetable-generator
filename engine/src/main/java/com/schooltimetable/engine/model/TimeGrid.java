package com.schooltimetable.engine.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The weekly structure: Days and Periods, the same Periods every Day (PRD A1). */
public record TimeGrid(List<String> days, List<Period> periods) {

  public TimeGrid {
    days = List.copyOf(Objects.requireNonNull(days, "days"));
    periods = List.copyOf(Objects.requireNonNull(periods, "periods"));
  }

  public int dayCount() {
    return days.size();
  }

  public int periodCount() {
    return periods.size();
  }

  public boolean contains(Slot slot) {
    return slot.day() >= 0
        && slot.day() < dayCount()
        && slot.period() >= 0
        && slot.period() < periodCount();
  }

  /**
   * Whether a Session of {@code length} Periods starting at {@code start} stays inside one Day
   * without crossing a Break (H10).
   */
  public boolean fits(Slot start, int length) {
    if (length < 1 || !contains(start) || start.period() + length > periodCount()) {
      return false;
    }
    for (int p = start.period(); p < start.period() + length - 1; p++) {
      if (periods.get(p).breakAfter()) {
        return false;
      }
    }
    return true;
  }

  /** The Slots occupied by a Session of {@code length} starting at {@code start}. */
  public List<Slot> occupied(Slot start, int length) {
    List<Slot> slots = new ArrayList<>(length);
    for (int i = 0; i < length; i++) {
      slots.add(new Slot(start.day(), start.period() + i));
    }
    return slots;
  }
}
