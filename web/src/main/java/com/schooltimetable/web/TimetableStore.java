package com.schooltimetable.web;

import com.schooltimetable.engine.solver.SolveStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of Timetables as JSON documents of Assignments, implemented outside this module. */
public interface TimetableStore {

  record TimetableSummary(UUID id, SolveStatus solverStatus, Instant createdAt) {}

  record StoredTimetable(UUID id, UUID problemId, SolveStatus solverStatus, String assignments) {}

  /** Stores a new Timetable and returns its id. */
  UUID create(UUID problemId, SolveStatus solverStatus, String assignments);

  Optional<StoredTimetable> find(UUID id);

  /** The Timetables of a Problem, newest first. */
  List<TimetableSummary> listOf(UUID problemId);

  void replaceAssignments(UUID id, String assignments);
}
