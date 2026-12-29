package com.schooltimetable.web;

import com.schooltimetable.web.ProblemStore.ProblemSummary;
import com.schooltimetable.web.ProblemStore.StoredProblem;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/problems")
class ProblemController {

  record Created(UUID id, String name) {}

  record ProblemView(UUID id, String name, JsonNode document) {}

  private final ProblemStore store;
  private final Problems problems;
  private final JsonBodies json;
  private final JsonMapper mapper;

  ProblemController(ProblemStore store, Problems problems, JsonBodies json, JsonMapper mapper) {
    this.store = store;
    this.problems = problems;
    this.json = json;
    this.mapper = mapper;
  }

  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<Created> create(@RequestBody(required = false) byte[] body) {
    ProblemDocument document = json.read(body == null ? new byte[0] : body, ProblemDocument.class);
    try {
      document.toProblem();
    } catch (IllegalArgumentException e) {
      throw ApiErrors.invalidDocument(e.getMessage(), e);
    }
    UUID id = store.create(document.name(), json.write(document));
    return ResponseEntity.created(URI.create("/api/problems/" + id))
        .body(new Created(id, document.name()));
  }

  @GetMapping
  List<ProblemSummary> list() {
    return store.list();
  }

  @GetMapping("/{id}")
  ProblemView get(@PathVariable UUID id) {
    StoredProblem problem = problems.require(id);
    return new ProblemView(problem.id(), problem.name(), mapper.readTree(problem.document()));
  }
}
