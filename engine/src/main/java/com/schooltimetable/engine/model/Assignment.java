package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** A Session placed at a starting Slot, with one Room per Room type of its Lesson, in order. */
public record Assignment(SessionId session, Slot start, List<String> roomIds) {
  public Assignment {
    Objects.requireNonNull(session, "session");
    Objects.requireNonNull(start, "start");
    roomIds = List.copyOf(Objects.requireNonNull(roomIds, "roomIds"));
  }

  /** An Assignment with at most one Room. */
  public Assignment(SessionId session, Slot start, Optional<String> roomId) {
    this(session, start, roomId.stream().toList());
  }

  /** The Room of an Assignment with at most one. */
  public Optional<String> roomId() {
    if (roomIds.size() > 1) {
      throw new IllegalStateException("Session " + session + " has several Rooms");
    }
    return roomIds.stream().findFirst();
  }
}
