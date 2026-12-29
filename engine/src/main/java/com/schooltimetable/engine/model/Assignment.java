package com.schooltimetable.engine.model;

import java.util.Objects;
import java.util.Optional;

/** A Session placed at a starting Slot, with a Room when its Lesson requires a Room type. */
public record Assignment(SessionId session, Slot start, Optional<String> roomId) {
  public Assignment {
    Objects.requireNonNull(session, "session");
    Objects.requireNonNull(start, "start");
    Objects.requireNonNull(roomId, "roomId");
  }
}
