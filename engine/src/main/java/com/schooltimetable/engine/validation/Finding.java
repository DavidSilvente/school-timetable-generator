package com.schooltimetable.engine.validation;

import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/** A failed Check: the entities involved and, where the reason is a count, its numbers. */
public record Finding(
    Check check,
    List<String> teacherIds,
    List<String> studentSetIds,
    List<String> roomIds,
    List<String> lessonIds,
    List<String> blockIds,
    List<SessionId> sessions,
    Optional<String> roomType,
    OptionalInt required,
    OptionalInt available,
    Optional<Slot> slot) {

  public Finding {
    Objects.requireNonNull(check, "check");
    teacherIds = List.copyOf(teacherIds);
    studentSetIds = List.copyOf(studentSetIds);
    roomIds = List.copyOf(roomIds);
    lessonIds = List.copyOf(lessonIds);
    blockIds = List.copyOf(blockIds);
    sessions = List.copyOf(sessions);
    Objects.requireNonNull(roomType, "roomType");
    Objects.requireNonNull(required, "required");
    Objects.requireNonNull(available, "available");
    Objects.requireNonNull(slot, "slot");
  }
}
