package com.schooltimetable.engine.model;

import java.util.Comparator;
import java.util.Objects;

/** A Session is identified by its Lesson and its zero-based position in the Lesson. */
public record SessionId(String lessonId, int index) implements Comparable<SessionId> {

  private static final Comparator<SessionId> ORDER =
      Comparator.comparing(SessionId::lessonId).thenComparingInt(SessionId::index);

  public SessionId {
    Objects.requireNonNull(lessonId, "lessonId");
  }

  @Override
  public int compareTo(SessionId other) {
    return ORDER.compare(this, other);
  }

  @Override
  public String toString() {
    return lessonId + "#" + index;
  }
}
