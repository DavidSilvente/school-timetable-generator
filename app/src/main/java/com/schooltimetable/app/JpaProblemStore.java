package com.schooltimetable.app;

import com.schooltimetable.persistence.ProblemEntity;
import com.schooltimetable.persistence.ProblemRepository;
import com.schooltimetable.web.ProblemStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class JpaProblemStore implements ProblemStore {

  private final ProblemRepository repository;

  JpaProblemStore(ProblemRepository repository) {
    this.repository = repository;
  }

  @Override
  public UUID create(String name, String document) {
    UUID id = UUID.randomUUID();
    repository.save(new ProblemEntity(id, name, document, Instant.now()));
    return id;
  }

  @Override
  public Optional<StoredProblem> find(UUID id) {
    return repository
        .findById(id)
        .map(p -> new StoredProblem(p.getId(), p.getName(), p.getDocument()));
  }

  @Override
  public void updateDocument(UUID id, String document) {
    ProblemEntity problem = repository.findById(id).orElseThrow();
    problem.setDocument(document);
    repository.save(problem);
  }

  @Override
  public List<ProblemSummary> list() {
    return repository.findAllByOrderByCreatedAtDesc().stream()
        .map(p -> new ProblemSummary(p.getId(), p.getName(), p.getCreatedAt()))
        .toList();
  }
}
