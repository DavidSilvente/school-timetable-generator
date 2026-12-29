package com.schooltimetable.engine.model;

import java.util.Objects;

/** One weekly meeting of a Lesson, lasting {@code length} consecutive Periods. */
public record Session(SessionId id, Lesson lesson, int length) {
  public Session {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(lesson, "lesson");
  }
}
