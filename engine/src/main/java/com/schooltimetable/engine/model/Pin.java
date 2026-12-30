package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A fixed Assignment the engine must keep (H8): a starting Slot and optionally Rooms, by role:
 * entry i fixes the Room of the i-th Room type, and an empty or missing entry leaves it free.
 */
public record Pin(SessionId session, Slot start, List<Optional<String>> roomIds) {
  public Pin {
    Objects.requireNonNull(session, "session");
    Objects.requireNonNull(start, "start");
    roomIds = List.copyOf(Objects.requireNonNull(roomIds, "roomIds"));
  }

  /** A Pin that fixes at most the Room of the first role. */
  public Pin(SessionId session, Slot start, Optional<String> roomId) {
    this(session, start, roomId.isPresent() ? List.of(roomId) : List.of());
  }

  /** The Room of a Pin of at most one role. */
  public Optional<String> roomId() {
    if (roomIds.size() > 1) {
      throw new IllegalStateException("Pin of session " + session + " has several roles");
    }
    return roomIds.stream().findFirst().flatMap(room -> room);
  }
}
