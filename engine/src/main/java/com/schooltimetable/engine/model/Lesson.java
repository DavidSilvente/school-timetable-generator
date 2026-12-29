package com.schooltimetable.engine.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A Subject taught by Teachers to pairwise non-overlapping Student sets, as Sessions of the given
 * lengths, optionally requiring a Room type.
 */
public record Lesson(
    String id,
    String subjectId,
    List<String> teacherIds,
    List<String> studentSetIds,
    List<Integer> sessionLengths,
    Optional<String> roomType) {

  public Lesson {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(subjectId, "subjectId");
    teacherIds = List.copyOf(Objects.requireNonNull(teacherIds, "teacherIds"));
    studentSetIds = List.copyOf(Objects.requireNonNull(studentSetIds, "studentSetIds"));
    sessionLengths = List.copyOf(Objects.requireNonNull(sessionLengths, "sessionLengths"));
    Objects.requireNonNull(roomType, "roomType");
  }

  public List<Session> sessions() {
    List<Session> sessions = new ArrayList<>(sessionLengths.size());
    for (int i = 0; i < sessionLengths.size(); i++) {
      sessions.add(new Session(new SessionId(id, i), this, sessionLengths.get(i)));
    }
    return sessions;
  }
}
