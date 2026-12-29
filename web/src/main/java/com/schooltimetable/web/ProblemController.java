package com.schooltimetable.web;

import com.schooltimetable.engine.validation.Finding;
import com.schooltimetable.engine.validation.PreValidator;
import com.schooltimetable.web.ProblemStore.ProblemSummary;
import com.schooltimetable.web.ProblemStore.StoredProblem;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/problems")
class ProblemController {

  record Created(UUID id, String name) {}

  record ProblemView(UUID id, String name, JsonNode document) {}

  record PinRequest(Integer day, Integer period, String roomId) {}

  record Pins(List<ProblemDocument.PinDoc> pins) {}

  record Checks(List<Finding> findings) {}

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
    validate(document);
    return stored(document);
  }

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  ResponseEntity<Created> importCsv(
      @RequestParam(required = false) String name,
      @RequestParam(required = false) List<MultipartFile> files,
      @RequestHeader(name = "Sec-Fetch-Site", required = false) String site) {
    // A form of another site reaches this without a CORS preflight, unlike the JSON import.
    if (site != null && !site.equals("same-origin") && !site.equals("none")) {
      throw ApiErrors.forbidden("No se permite importar desde otro sitio.");
    }
    String problemName = TimetableController.requiredName(name);
    return stored(CsvImport.read(problemName, files == null ? List.of() : files));
  }

  private ResponseEntity<Created> stored(ProblemDocument document) {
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

  @GetMapping("/{id}/checks")
  Checks checks(@PathVariable UUID id) {
    return new Checks(PreValidator.check(problems.model(id)));
  }

  @PutMapping(value = "/{id}/pins/{lessonId}/{index}", consumes = MediaType.APPLICATION_JSON_VALUE)
  Pins pin(
      @PathVariable UUID id,
      @PathVariable String lessonId,
      @PathVariable int index,
      @RequestBody(required = false) byte[] body) {
    ProblemDocument document = problems.document(id);
    PinRequest request = json.read(body == null ? new byte[0] : body, PinRequest.class);
    List<ProblemDocument.PinDoc> pins = pinsWithout(document, lessonId, index);
    pins.add(
        new ProblemDocument.PinDoc(
            lessonId, index, request.day(), request.period(), request.roomId()));
    ProblemDocument pinned = document.withPins(pins);
    validate(pinned);
    store.updateDocument(id, json.write(pinned));
    return new Pins(pins);
  }

  @DeleteMapping("/{id}/pins/{lessonId}/{index}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void unpin(@PathVariable UUID id, @PathVariable String lessonId, @PathVariable int index) {
    ProblemDocument document = problems.document(id);
    List<ProblemDocument.PinDoc> pins = pinsWithout(document, lessonId, index);
    store.updateDocument(id, json.write(document.withPins(pins)));
  }

  private static List<ProblemDocument.PinDoc> pinsWithout(
      ProblemDocument document, String lessonId, int index) {
    List<ProblemDocument.PinDoc> pins = new ArrayList<>(document.pins());
    pins.removeIf(pin -> pin.lessonId().equals(lessonId) && pin.index() == index);
    return pins;
  }

  private static void validate(ProblemDocument document) {
    try {
      document.toProblem();
    } catch (IllegalArgumentException e) {
      throw ApiErrors.invalidDocument(e.getMessage(), e);
    }
  }
}
