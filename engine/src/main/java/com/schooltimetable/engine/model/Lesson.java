package com.schooltimetable.engine.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A Subject taught by Teachers to pairwise non-overlapping Student sets, as Sessions of the given
 * lengths, requiring a Room of each of its Room types: each entry is a role of its Sessions, and a
 * type may repeat.
 */
public record Lesson(
    String id,
    String subjectId,
    List<String> teacherIds,
    List<String> studentSetIds,
    List<Integer> sessionLengths,
    List<String> roomTypes) {

  public Lesson {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(subjectId, "subjectId");
    teacherIds = List.copyOf(Objects.requireNonNull(teacherIds, "teacherIds"));
    studentSetIds = List.copyOf(Objects.requireNonNull(studentSetIds, "studentSetIds"));
    sessionLengths = List.copyOf(Objects.requireNonNull(sessionLengths, "sessionLengths"));
    roomTypes = List.copyOf(Objects.requireNonNull(roomTypes, "roomTypes"));
  }

  /** A Lesson with at most one Room type, as the web app and the CSV import have it. */
  public Lesson(
      String id,
      String subjectId,
      List<String> teacherIds,
      List<String> studentSetIds,
      List<Integer> sessionLengths,
      Optional<String> roomType) {
    this(id, subjectId, teacherIds, studentSetIds, sessionLengths, roomType.stream().toList());
  }

  /** The Room type of a Lesson with at most one. */
  public Optional<String> roomType() {
    if (roomTypes.size() > 1) {
      throw new IllegalStateException("Lesson " + id + " has several Room types");
    }
    return roomTypes.stream().findFirst();
  }

  public List<Session> sessions() {
    List<Session> sessions = new ArrayList<>(sessionLengths.size());
    for (int i = 0; i < sessionLengths.size(); i++) {
      sessions.add(new Session(new SessionId(id, i), this, sessionLengths.get(i)));
    }
    return sessions;
  }
}
