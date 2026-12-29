package com.schooltimetable.web;

import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import jakarta.annotation.PreDestroy;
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

  /** The final event of a solve. */
  record Outcome(String event, Object data) {}

  record Finished(SolveStatus status, UUID timetableId) {}

  record Failed(String detail) {}

  private static final Logger LOG = LoggerFactory.getLogger(SolveService.class);

  // One at a time: CP-SAT already uses every core.
  private final ExecutorService executor = Executors.newSingleThreadExecutor();
  private final Map<UUID, CompletableFuture<Outcome>> solves = new ConcurrentHashMap<>();

  private final Solver solver;
  private final TimetableStore store;
  private final JsonBodies json;

  SolveService(Solver solver, TimetableStore store, JsonBodies json) {
    this.solver = solver;
    this.store = store;
    this.json = json;
  }

  /**
   * @param basedOn the Timetable being regenerated, or null
   */
  UUID start(UUID problemId, UUID basedOn, Problem problem, SolveOptions options) {
    UUID solveId = UUID.randomUUID();
    solves.put(
        solveId,
        CompletableFuture.supplyAsync(() -> run(problemId, basedOn, problem, options), executor)
            .exceptionally(SolveService::failed));
    return solveId;
  }

  Optional<CompletableFuture<Outcome>> find(UUID solveId) {
    return Optional.ofNullable(solves.get(solveId));
  }

  private Outcome run(UUID problemId, UUID basedOn, Problem problem, SolveOptions options) {
    SolveResult result = solver.solve(problem, options);
    UUID timetableId =
        result
            .timetable()
            .map(timetable ->
                store.create(
                    problemId,
                    result.status(),
                    json.write(timetable.assignments().stream().map(AssignmentDoc::of).toList()),
                    basedOn))
            .orElse(null);
    return new Outcome("finished", new Finished(result.status(), timetableId));
  }

  private static Outcome failed(Throwable error) {
    LOG.error("Solve failed", error);
    return new Outcome("failed", new Failed("No se ha podido generar el horario."));
  }

  @PreDestroy
  void shutdown() {
    executor.shutdownNow();
  }
}
