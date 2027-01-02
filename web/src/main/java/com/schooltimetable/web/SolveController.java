package com.schooltimetable.web;

import com.schooltimetable.engine.solver.SolveOptions;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
class SolveController {

  record SolveRequest(Integer timeLimitSeconds) {}

  record Accepted(UUID solveId) {}

  private final Problems problems;
  private final SolveService solves;
  private final JsonBodies json;

  SolveController(Problems problems, SolveService solves, JsonBodies json) {
    this.problems = problems;
    this.solves = solves;
    this.json = json;
  }

  @PostMapping(value = "/problems/{id}/solves", consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  Accepted solve(@PathVariable UUID id, @RequestBody(required = false) byte[] body) {
    var problem = problems.model(id);
    var options = new SolveOptions(timeLimit(json, body));
    return new Accepted(solves.start(id, null, problem, options));
  }

  /** The time limit of a solve request body, which is optional. */
  static Duration timeLimit(JsonBodies json, byte[] body) {
    Integer requested =
        body == null || body.length == 0
            ? null
            : json.read(body, SolveRequest.class).timeLimitSeconds();
    int seconds = requested == null ? 120 : requested;
    if (seconds < 1 || seconds > 120) {
      throw ApiErrors.invalidDocument("timeLimitSeconds debe estar entre 1 y 120.");
    }
    return Duration.ofSeconds(seconds);
  }

  @GetMapping(value = "/solves/{solveId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter events(@PathVariable UUID solveId) {
    Solve solve = require(solveId);
    // No timeout: a queued or long solve outlasts the container's default of 30 s.
    SseEmitter emitter = new SseEmitter(0L);
    solve.subscribe(emitter);
    return emitter;
  }

  @PostMapping("/solves/{solveId}/cancellation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancel(@PathVariable UUID solveId) {
    solves.cancel(require(solveId));
  }

  private Solve require(UUID solveId) {
    return solves
        .find(solveId)
        .orElseThrow(() -> ApiErrors.notFound("No existe la resolución " + solveId + "."));
  }
}
