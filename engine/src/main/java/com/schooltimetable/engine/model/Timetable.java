package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;

/**
 * A set of Assignments. Not validated against a Problem: the Verifier reports missing, duplicate
 * and unknown Sessions (H4).
 */
public record Timetable(List<Assignment> assignments) {
  public Timetable {
    assignments = List.copyOf(Objects.requireNonNull(assignments, "assignments"));
  }
}
