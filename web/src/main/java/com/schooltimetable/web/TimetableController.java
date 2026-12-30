package com.schooltimetable.web;

import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.EntityKind;
import com.schooltimetable.engine.verifier.HardConstraint;
import com.schooltimetable.engine.verifier.MoveTargets;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.SoftScore;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import com.schooltimetable.web.TimetableStore.StoredTimetable;
import com.schooltimetable.web.TimetableStore.TimetableSummary;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class TimetableController {

  record Move(Integer day, Integer period, String roomId) {}

  record NewVersion(String name) {}

  record Target(int day, int period, boolean valid, String roomId) {}

  private static final int MAX_NAME_LENGTH = 100;

  record TimetableView(
      UUID id,
      UUID problemId,
      SolveStatus solverStatus,
      List<AssignmentDoc> assignments,
      Report report,
      UUID basedOn,
      String name) {}

  record Report(boolean feasible, List<Violation> violations, Score softScore) {}

  record Violation(
      HardConstraint constraint, List<SessionId> sessions, List<String> resourceIds, Slot slot) {}

  record Score(long total, Map<SoftConstraint, Long> byConstraint, List<Penalty> penalties) {}

  record Penalty(
      SoftConstraint constraint,
      EntityKind entityKind,
      String entityId,
      Integer day,
      int count,
      long cost,
      List<SessionId> sessions) {}

  private final TimetableStore store;
  private final Problems problems;
  private final SolveService solves;
  private final JsonBodies json;

  TimetableController(
      TimetableStore store, Problems problems, SolveService solves, JsonBodies json) {
    this.store = store;
    this.problems = problems;
    this.solves = solves;
    this.json = json;
  }

  @GetMapping("/problems/{problemId}/timetables")
  List<TimetableSummary> list(@PathVariable UUID problemId) {
    problems.require(problemId);
    return store.listOf(problemId);
  }

  @GetMapping("/timetables/{id}")
  TimetableView get(@PathVariable UUID id) {
    StoredTimetable timetable = require(id);
    return view(timetable, problemOf(timetable), assignments(timetable));
  }

  /** Solves the current Problem again, changing as few Sessions of this Timetable as possible. */
  @PostMapping(
      value = "/timetables/{id}/regenerations",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  SolveController.Accepted regenerate(
      @PathVariable UUID id, @RequestBody(required = false) byte[] body) {
    StoredTimetable source = require(id);
    Problem problem = problems.model(source.problemId(), reference(source));
    var options = new SolveOptions(SolveController.timeLimit(json, body), true);
    return new SolveController.Accepted(solves.start(source.problemId(), id, problem, options));
  }

  /** Saves a named, read-only copy of a Timetable. */
  @PostMapping(value = "/timetables/{id}/versions", consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  TimetableView saveVersion(@PathVariable UUID id, @RequestBody(required = false) byte[] body) {
    StoredTimetable source = require(id);
    NewVersion version = json.read(body == null ? new byte[0] : body, NewVersion.class);
    String name = requiredName(version.name());
    UUID versionId =
        store.create(
            source.problemId(),
            source.solverStatus(),
            source.assignments(),
            source.basedOn(),
            name);
    return get(versionId);
  }

  /** A name given by the user, stripped. */
  static String requiredName(String raw) {
    String name = raw == null ? "" : raw.strip();
    if (name.isEmpty()) {
      throw ApiErrors.badRequest("Falta el campo obligatorio name.");
    }
    if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
      throw ApiErrors.badRequest(
          "El nombre no puede tener más de " + MAX_NAME_LENGTH + " caracteres.");
    }
    return name;
  }

  @GetMapping("/timetables/{id}/export.csv")
  ResponseEntity<byte[]> export(@PathVariable UUID id) {
    StoredTimetable timetable = require(id);
    byte[] csv = TimetableCsv.write(problems.model(timetable.problemId()), assignments(timetable));
    return ResponseEntity.ok()
        .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"horario.csv\"")
        .body(csv);
  }

  /** Where one Session can be moved without breaking a Hard constraint. */
  @GetMapping("/timetables/{id}/assignments/{lessonId}/{index}/targets")
  List<Target> targets(
      @PathVariable UUID id, @PathVariable String lessonId, @PathVariable int index) {
    StoredTimetable timetable = require(id);
    Problem problem = problemOf(timetable);
    SessionId session = new SessionId(lessonId, index);
    if (problem.session(session).isEmpty()) {
      throw ApiErrors.notFound("No existe la sesión " + session + ".");
    }
    return MoveTargets.of(problem, reference(timetable), session).stream()
        .map(t ->
            new Target(t.start().day(), t.start().period(), t.valid(), t.roomId().orElse(null)))
        .toList();
  }

  @PutMapping(
      value = "/timetables/{id}/assignments/{lessonId}/{index}",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  TimetableView move(
      @PathVariable UUID id,
      @PathVariable String lessonId,
      @PathVariable int index,
      @RequestBody(required = false) byte[] body) {
    StoredTimetable timetable = require(id);
    if (timetable.isVersion()) {
      throw ApiErrors.conflict("Las versiones guardadas no se pueden modificar.");
    }
    Problem problem = problemOf(timetable);
    SessionId session = new SessionId(lessonId, index);
    if (problem.session(session).isEmpty()) {
      throw ApiErrors.badRequest("No existe la sesión " + session + ".");
    }
    Move move = json.read(body == null ? new byte[0] : body, Move.class);
    if (move.day() == null || move.period() == null) {
      throw ApiErrors.badRequest(
          "Falta el campo obligatorio " + (move.day() == null ? "day" : "period") + ".");
    }
    Slot slot = new Slot(move.day(), move.period());
    if (!problem.timeGrid().contains(slot)) {
      throw ApiErrors.badRequest("La casilla " + slot + " está fuera de la rejilla.");
    }
    AssignmentDoc moved =
        new AssignmentDoc(lessonId, index, slot.day(), slot.period(), move.roomId());
    List<AssignmentDoc> assignments = new ArrayList<>(assignments(timetable));
    assignments.replaceAll(a -> a.session().equals(session) ? moved : a);
    store.replaceAssignments(id, json.write(assignments));
    return view(timetable, problem, assignments);
  }

  private StoredTimetable require(UUID id) {
    return store.find(id).orElseThrow(() -> ApiErrors.notFound("No existe el horario " + id + "."));
  }

  /** The Problem a Timetable is verified against: a regenerated one has its source as Reference. */
  private Problem problemOf(StoredTimetable timetable) {
    UUID basedOn = timetable.basedOn();
    return basedOn == null
        ? problems.model(timetable.problemId())
        : problems.model(timetable.problemId(), reference(require(basedOn)));
  }

  private Timetable reference(StoredTimetable timetable) {
    return timetableOf(assignments(timetable));
  }

  private static Timetable timetableOf(List<AssignmentDoc> assignments) {
    return new Timetable(assignments.stream().map(AssignmentDoc::toAssignment).toList());
  }

  private List<AssignmentDoc> assignments(StoredTimetable timetable) {
    return Arrays.asList(json.readStored(timetable.assignments(), AssignmentDoc[].class));
  }

  private static TimetableView view(
      StoredTimetable timetable, Problem problem, List<AssignmentDoc> assignments) {
    VerificationReport report = TimetableVerifier.verify(problem, timetableOf(assignments));
    return new TimetableView(
        timetable.id(),
        timetable.problemId(),
        timetable.solverStatus(),
        assignments,
        new Report(
            report.isFeasible(),
            report.violations().stream()
                .map(v ->
                    new Violation(
                        v.constraint(), v.sessions(), v.resourceIds(), v.slot().orElse(null)))
                .toList(),
            score(report.softScore())),
        timetable.basedOn(),
        timetable.name());
  }

  /** Penalties by constraint, costliest first, then by entity id and Day. */
  private static Score score(SoftScore score) {
    Map<SoftConstraint, Long> byConstraint = new EnumMap<>(SoftConstraint.class);
    // The web app has no Teacher limits, so S5 and S6 are not part of its Score.
    for (SoftConstraint constraint : EnumSet.range(SoftConstraint.GAPS, SoftConstraint.CHANGES)) {
      byConstraint.put(constraint, score.total(constraint));
    }
    List<Penalty> penalties =
        score.penalties().stream()
            .map(p ->
                new Penalty(
                    p.constraint(),
                    p.entityKind(),
                    p.entityId(),
                    p.day().orElse(null),
                    p.count(),
                    p.cost(),
                    score.sessionsOf(p)))
            .sorted(
                Comparator.comparing(Penalty::constraint)
                    .thenComparing(Penalty::cost, Comparator.reverseOrder())
                    .thenComparing(Penalty::entityId)
                    .thenComparing(Penalty::day, Comparator.nullsFirst(Comparator.naturalOrder())))
            .toList();
    return new Score(score.total(), byConstraint, penalties);
  }
}
