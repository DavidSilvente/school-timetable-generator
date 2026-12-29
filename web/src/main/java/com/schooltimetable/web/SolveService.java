package com.schooltimetable.web;

import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup;
import com.schooltimetable.engine.solver.diagnosis.Diagnoser;
import com.schooltimetable.engine.solver.diagnosis.Diagnosis;
import com.schooltimetable.engine.validation.Finding;
import com.schooltimetable.engine.validation.PreValidator;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Runs solves in the background and keeps their outcome in memory (ADR-0004: one instance). */
@Service
class SolveService {

  record Progress(long objective, int solutions, long elapsedMillis) {}

  /**
   * @param conflict why there is no timetable, or null when not INFEASIBLE or not diagnosed
   * @param cancelled whether the cancellation arrived before the solve ended
   */
  record Finished(SolveStatus status, UUID timetableId, Conflict conflict, boolean cancelled) {}

  record Conflict(boolean minimal, List<ConflictGroup> groups) {}

  record Failed(String detail) {}

  private static final Logger LOG = LoggerFactory.getLogger(SolveService.class);

  private static final Duration DIAGNOSIS_TIME_LIMIT = Duration.ofSeconds(10);

  // One at a time: CP-SAT already uses every core.
  private final ExecutorService executor = Executors.newSingleThreadExecutor();
  // Virtual threads: a stalled client blocks only the thread of its solve's delivery.
  private final ExecutorService sender = Executors.newVirtualThreadPerTaskExecutor();
  private final Map<UUID, Solve> solves = new ConcurrentHashMap<>();

  private final Solver solver;
  private final Diagnoser diagnoser;
  private final TimetableStore store;
  private final JsonBodies json;

  SolveService(Solver solver, Diagnoser diagnoser, TimetableStore store, JsonBodies json) {
    this.solver = solver;
    this.diagnoser = diagnoser;
    this.store = store;
    this.json = json;
  }

  /**
   * Refuses a Problem that fails a check before anything is solved.
   *
   * @param basedOn the Timetable being regenerated, or null
   */
  UUID start(UUID problemId, UUID basedOn, Problem problem, SolveOptions options) {
    List<Finding> findings = PreValidator.check(problem);
    if (!findings.isEmpty()) {
      throw ApiErrors.unsolvable(findings);
    }
    UUID solveId = UUID.randomUUID();
    Solve solve = new Solve(sender);
    solves.put(solveId, solve);
    var _ =
        CompletableFuture.runAsync(
                () -> {
                  if (solve.start()) {
                    solve.finish(run(solve, problemId, basedOn, problem, options));
                  }
                },
                executor)
            .exceptionally(error -> {
              solve.finish(failed(error));
              return null;
            });
    return solveId;
  }

  Optional<Solve> find(UUID solveId) {
    return Optional.ofNullable(solves.get(solveId));
  }

  /** Stops a solve; one still queued finishes at once, without running. */
  void cancel(Solve solve) {
    if (solve.cancel()) {
      solve.finish(finished(new Finished(SolveStatus.UNKNOWN, null, null, true)));
    }
  }

  private Solve.Event run(
      Solve solve, UUID problemId, UUID basedOn, Problem problem, SolveOptions options) {
    SolveResult result =
        solver.solve(
            problem,
            options,
            step ->
                solve.progress(
                    new Solve.Event(
                        "progress",
                        new Progress(
                            step.objective(), step.solutions(), step.elapsed().toMillis()))),
            solve.cancellation());
    boolean cancelled = solve.end();
    UUID timetableId =
        result
            .timetable()
            .map(timetable ->
                store.create(
                    problemId,
                    result.status(),
                    json.write(timetable.assignments().stream().map(AssignmentDoc::of).toList()),
                    basedOn,
                    null))
            .orElse(null);
    Conflict conflict =
        result.status() == SolveStatus.INFEASIBLE && !cancelled ? conflict(problem) : null;
    return finished(new Finished(result.status(), timetableId, conflict, cancelled));
  }

  private static Solve.Event finished(Finished data) {
    return new Solve.Event("finished", data);
  }

  private Conflict conflict(Problem problem) {
    Diagnosis diagnosis = diagnoser.diagnose(problem, new SolveOptions(DIAGNOSIS_TIME_LIMIT));
    return diagnosis.status() == Diagnosis.Status.CONFLICT_FOUND
        ? new Conflict(diagnosis.minimal(), diagnosis.conflict())
        : null;
  }

  private static Solve.Event failed(Throwable error) {
    LOG.error("Solve failed", error);
    return new Solve.Event("failed", new Failed("No se ha podido generar el horario."));
  }

  @PreDestroy
  void shutdown() {
    executor.shutdownNow();
    sender.shutdownNow();
  }
}
