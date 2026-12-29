package com.schooltimetable.web;

import com.schooltimetable.engine.solver.SolveStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of Timetables as JSON documents of Assignments, implemented outside this module. */
public interface TimetableStore {

  record TimetableSummary(
      UUID id, SolveStatus solverStatus, Instant createdAt, UUID basedOn, String name) {}

  /**
   * A stored Timetable.
   *
   * @param name the name of a saved Version, or null for a working Timetable
   */
  record StoredTimetable(
      UUID id,
      UUID problemId,
      SolveStatus solverStatus,
      String assignments,
      UUID basedOn,
      String name) {

    /** A saved Version has a name and is read-only. */
    public boolean isVersion() {
      return name != null;
    }
  }

  /**
   * Stores a new Timetable and returns its id.
   *
   * @param basedOn the Timetable it was regenerated from, or null
   * @param name the name when it is a saved Version, or null
   */
  UUID create(
      UUID problemId, SolveStatus solverStatus, String assignments, UUID basedOn, String name);

  Optional<StoredTimetable> find(UUID id);

  /** The Timetables of a Problem, newest first. */
  List<TimetableSummary> listOf(UUID problemId);

  void replaceAssignments(UUID id, String assignments);
}
