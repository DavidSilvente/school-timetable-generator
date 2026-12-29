package com.schooltimetable.web;

import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Timetable;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Stored Problems and the engine model rebuilt from their documents. */
@Component
class Problems {

  private final ProblemStore store;
  private final JsonBodies json;

  Problems(ProblemStore store, JsonBodies json) {
    this.store = store;
    this.json = json;
  }

  ProblemStore.StoredProblem require(UUID id) {
    return store
        .find(id)
        .orElseThrow(() -> ApiErrors.notFound("No existe el problema " + id + "."));
  }

  ProblemDocument document(UUID id) {
    return json.readStored(require(id).document(), ProblemDocument.class);
  }

  Problem model(UUID id) {
    return document(id).toProblem();
  }

  Problem model(UUID id, Timetable reference) {
    return document(id).toProblem(Optional.of(reference));
  }
}
