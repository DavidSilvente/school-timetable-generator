package com.schooltimetable.app;

import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.persistence.TimetableEntity;
import com.schooltimetable.persistence.TimetableRepository;
import com.schooltimetable.web.TimetableStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class JpaTimetableStore implements TimetableStore {

  private final TimetableRepository repository;

  JpaTimetableStore(TimetableRepository repository) {
    this.repository = repository;
  }

  @Override
  public UUID create(
      UUID problemId, SolveStatus solverStatus, String assignments, UUID basedOn, String name) {
    UUID id = UUID.randomUUID();
    repository.save(
        new TimetableEntity(
            id, problemId, solverStatus, assignments, basedOn, name, Instant.now()));
    return id;
  }

  @Override
  public Optional<StoredTimetable> find(UUID id) {
    return repository
        .findById(id)
        .map(t ->
            new StoredTimetable(
                t.getId(),
                t.getProblemId(),
                t.getSolverStatus(),
                t.getAssignments(),
                t.getBasedOn(),
                t.getName()));
  }

  @Override
  public List<TimetableSummary> listOf(UUID problemId) {
    return repository.findByProblemIdOrderByCreatedAtDesc(problemId).stream()
        .map(t ->
            new TimetableSummary(
                t.getId(), t.getSolverStatus(), t.getCreatedAt(), t.getBasedOn(), t.getName()))
        .toList();
  }

  @Override
  public void replaceAssignments(UUID id, String assignments) {
    TimetableEntity timetable = repository.findById(id).orElseThrow();
    timetable.setAssignments(assignments);
    repository.save(timetable);
  }
}
