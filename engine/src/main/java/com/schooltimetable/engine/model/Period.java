package com.schooltimetable.engine.model;

import java.util.Objects;

/** One row of the Time grid; {@code breakAfter} means a Break follows it. */
public record Period(String label, boolean breakAfter) {
  public Period {
    Objects.requireNonNull(label, "label");
  }
}
