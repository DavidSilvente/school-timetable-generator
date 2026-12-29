package com.schooltimetable.web;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of Problem documents, implemented outside this module. */
public interface ProblemStore {

  record ProblemSummary(UUID id, String name, Instant createdAt) {}

  record StoredProblem(UUID id, String name, String document) {}

  /** Stores a new document and returns its id. */
  UUID create(String name, String document);

  Optional<StoredProblem> find(UUID id);

  /** Replaces the document of an existing Problem. */
  void updateDocument(UUID id, String document);

  /** Newest first. */
  List<ProblemSummary> list();
}
