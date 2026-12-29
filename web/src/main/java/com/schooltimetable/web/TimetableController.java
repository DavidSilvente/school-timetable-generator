package com.schooltimetable.web;

import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.HardConstraint;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import com.schooltimetable.web.TimetableStore.StoredTimetable;
import com.schooltimetable.web.TimetableStore.TimetableSummary;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class TimetableController {

  record Move(Integer day, Integer period, String roomId) {}

  record TimetableView(
      UUID id,
      UUID problemId,
      SolveStatus solverStatus,
      List<AssignmentDoc> assignments,
      Report report) {}

  record Report(boolean feasible, List<Violation> violations, Score softScore) {}

  record Violation(
      HardConstraint constraint, List<SessionId> sessions, List<String> resourceIds, Slot slot) {}

  record Score(long total, Map<SoftConstraint, Long> byConstraint) {}

  private final TimetableStore store;
  private final Problems problems;
  private final JsonBodies json;

  TimetableController(TimetableStore store, Problems problems, JsonBodies json) {
    this.store = store;
    this.problems = problems;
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
    return view(timetable, problems.model(timetable.problemId()), assignments(timetable));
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
    Problem problem = problems.model(timetable.problemId());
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

  private List<AssignmentDoc> assignments(StoredTimetable timetable) {
    return Arrays.asList(json.readStored(timetable.assignments(), AssignmentDoc[].class));
  }

  private static TimetableView view(
      StoredTimetable timetable, Problem problem, List<AssignmentDoc> assignments) {
    VerificationReport report =
        TimetableVerifier.verify(
            problem, new Timetable(assignments.stream().map(AssignmentDoc::toAssignment).toList()));
    Map<SoftConstraint, Long> byConstraint = new EnumMap<>(SoftConstraint.class);
    for (SoftConstraint constraint : SoftConstraint.values()) {
      byConstraint.put(constraint, report.softScore().total(constraint));
    }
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
            new Score(report.softScore().total(), byConstraint)));
  }
}
