package com.schooltimetable.engine.model;

import java.util.Objects;
import java.util.Optional;

/** A fixed Assignment the engine must keep: a starting Slot and optionally a Room (H8). */
public record Pin(SessionId session, Slot start, Optional<String> roomId) {
  public Pin {
    Objects.requireNonNull(session, "session");
    Objects.requireNonNull(start, "start");
    Objects.requireNonNull(roomId, "roomId");
  }
}
