package com.schooltimetable.app;

import static com.schooltimetable.app.ProblemApiTest.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.Cancellation;
import com.schooltimetable.engine.solver.SolveProgress;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.diagnosis.Diagnoser;
import com.schooltimetable.engine.solver.diagnosis.Diagnosis;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

/** A scripted solver, held while the tests subscribe and cancel. */
class SolveEventsApiTest extends ApiTest {

  @MockitoBean private Solver solver;
  @MockitoBean private Diagnoser diagnoser;

  @Test
  void anUndiagnosedInfeasibilityHasANullConflict() throws Exception {
    when(solver.solve(any(), any(), any(), any()))
        .thenReturn(SolveResult.without(SolveStatus.INFEASIBLE, Duration.ZERO));
    when(diagnoser.diagnose(any(), any()))
        .thenReturn(new Diagnosis(Diagnosis.Status.UNKNOWN, List.of(), false));

    String solveId =
        tree(post("/api/problems/" + importProblem() + "/solves", "{}")).get("solveId").asString();

    assertThat(get("/api/solves/" + solveId + "/events").body())
        .isEqualTo(
            "event:finished\ndata: "
                + "{\"status\":\"INFEASIBLE\",\"timetableId\":null,\"conflict\":null,\"cancelled\":false}\n\n");
  }

  @Test
  void deliversFailedToEarlyAndLateSubscribers() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    when(solver.solve(any(), any(), any(), any()))
        .thenAnswer(call -> {
          release.await(20, TimeUnit.SECONDS);
          throw new IllegalStateException("boom");
        });
    String problemId = importProblem();
    String solveId =
        tree(post("/api/problems/" + problemId + "/solves", "{}")).get("solveId").asString();
    String events = "/api/solves/" + solveId + "/events";

    var early =
        HttpClient.newHttpClient().sendAsync(request(events).build(), BodyHandlers.ofString());
    // Time for the subscription to reach the server while the solve is still running.
    assertThatThrownBy(() -> early.get(500, TimeUnit.MILLISECONDS))
        .isInstanceOf(TimeoutException.class);
    release.countDown();

    String expected =
        "event:failed\ndata: {\"detail\":\"No se ha podido generar el horario.\"}\n\n";
    assertThat(early.get(20, TimeUnit.SECONDS).body()).isEqualTo(expected);
    assertThat(get(events).body()).isEqualTo(expected);
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isZero();
  }

  @Test
  void streamsProgressThenTheFinalEventToEverySubscriber() throws Exception {
    CountDownLatch first = new CountDownLatch(1);
    CountDownLatch second = new CountDownLatch(1);
    when(solver.solve(any(), any(), any(), any()))
        .thenAnswer(call -> {
          Consumer<SolveProgress> listener = call.getArgument(2);
          listener.accept(new SolveProgress(1300, 1, Duration.ofMillis(10)));
          first.await(20, TimeUnit.SECONDS);
          listener.accept(new SolveProgress(1240, 2, Duration.ofMillis(4012)));
          second.await(20, TimeUnit.SECONDS);
          return feasible();
        });
    String events = events(solve(importProblem()));
    String earlier =
        "event:progress\ndata: {\"objective\":1300,\"solutions\":1,\"elapsedMillis\":10}\n\n";
    String later =
        "event:progress\ndata: {\"objective\":1240,\"solutions\":2,\"elapsedMillis\":4012}\n\n";

    try (BufferedReader one = subscribe(events);
        BufferedReader two = subscribe(events)) {
      assertThat(nextEvent(one)).isEqualTo(earlier);
      assertThat(nextEvent(two)).isEqualTo(earlier);
      first.countDown();
      assertThat(nextEvent(one)).isEqualTo(later);
      assertThat(nextEvent(two)).isEqualTo(later);
      // A subscriber that connects now gets the latest progress only.
      try (BufferedReader joined = subscribe(events)) {
        assertThat(nextEvent(joined)).isEqualTo(later);
        second.countDown();
        String finished = nextEvent(one);
        assertThat(finished).startsWith("event:finished\n").contains("\"cancelled\":false");
        assertThat(nextEvent(two)).isEqualTo(finished);
        assertThat(nextEvent(joined)).isEqualTo(finished);
        assertThat(nextEvent(one)).isEmpty();
        assertThat(nextEvent(joined)).isEmpty();
        // After the end: the latest progress and the final event, then the stream completes.
        assertThat(get(events).body()).isEqualTo(later + finished);
      }
    }
  }

  @Test
  void aCancelledSolveStoresItsTimetable() throws Exception {
    when(solver.solve(any(), any(), any(), any()))
        .thenAnswer(call -> {
          Consumer<SolveProgress> listener = call.getArgument(2);
          Cancellation cancellation = call.getArgument(3);
          listener.accept(new SolveProgress(0, 1, Duration.ZERO));
          awaitCancel(cancellation);
          return feasible();
        });
    String problemId = importProblem();
    String solveId = solve(problemId);

    try (BufferedReader stream = subscribe(events(solveId))) {
      assertThat(nextEvent(stream)).startsWith("event:progress\n");
      assertThat(cancel(solveId).statusCode()).isEqualTo(204);
      assertThat(cancel(solveId).statusCode()).isEqualTo(204);
      JsonNode finished = data(nextEvent(stream), "finished");

      assertThat(finished.get("cancelled").asBoolean()).isTrue();
      assertThat(finished.get("status").asString()).isEqualTo("FEASIBLE");
      JsonNode timetable = tree(get("/api/timetables/" + finished.get("timetableId").asString()));
      assertThat(timetable.get("solverStatus").asString()).isEqualTo("FEASIBLE");
      assertThat(timetable.get("assignments").size()).isEqualTo(2);
      // No effect after the end.
      assertThat(cancel(solveId).statusCode()).isEqualTo(204);
      assertThat(get(events(solveId)).body()).contains("\"cancelled\":true");
      assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(1);
    }
  }

  @Test
  void cancellingAfterTheEndDoesNotMarkTheSolveCancelled() throws Exception {
    when(solver.solve(any(), any(), any(), any())).thenReturn(feasible());
    String solveId = solve(importProblem());
    String before = get(events(solveId)).body();

    assertThat(cancel(solveId).statusCode()).isEqualTo(204);
    assertThat(get(events(solveId)).body()).isEqualTo(before).contains("\"cancelled\":false");
  }

  @Test
  void aQueuedSolveCancelledBeforeItStartsNeverRunsTheSolver() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    when(solver.solve(any(), any(), any(), any()))
        .thenAnswer(call -> {
          release.await(20, TimeUnit.SECONDS);
          return feasible();
        });
    String problemId = importProblem();
    String running = solve(problemId);
    String queued = solve(problemId);

    try {
      assertThat(cancel(queued).statusCode()).isEqualTo(204);
      assertThat(get(events(queued)).body())
          .isEqualTo(
              "event:finished\ndata: {\"status\":\"UNKNOWN\",\"timetableId\":null,"
                  + "\"conflict\":null,\"cancelled\":true}\n\n");
    } finally {
      release.countDown();
    }
    get(events(running));
    // The executor is past the queued solve once a later one has finished.
    get(events(solve(problemId)));

    verify(solver, times(2)).solve(any(), any(), any(), any());
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(2);
  }

  @Test
  void aCancelledSolveIsNotDiagnosed() throws Exception {
    when(solver.solve(any(), any(), any(), any()))
        .thenAnswer(call -> {
          Consumer<SolveProgress> listener = call.getArgument(2);
          listener.accept(new SolveProgress(0, 1, Duration.ZERO));
          awaitCancel(call.getArgument(3));
          return SolveResult.without(SolveStatus.INFEASIBLE, Duration.ZERO);
        });
    String solveId = solve(importProblem());

    try (BufferedReader stream = subscribe(events(solveId))) {
      nextEvent(stream);
      cancel(solveId);

      assertThat(nextEvent(stream))
          .isEqualTo(
              "event:finished\ndata: {\"status\":\"INFEASIBLE\",\"timetableId\":null,"
                  + "\"conflict\":null,\"cancelled\":true}\n\n");
    }
    verifyNoInteractions(diagnoser);
  }

  @Test
  void cancellingAnUnknownSolveIsNotFound() throws Exception {
    String solveId = UUID.randomUUID().toString();

    assertProblem(
        cancel(solveId), 404, "No encontrado", "No existe la resolución " + solveId + ".");
  }

  private String solve(String problemId) throws Exception {
    return tree(post("/api/problems/" + problemId + "/solves", "{}")).get("solveId").asString();
  }

  private static String events(String solveId) {
    return "/api/solves/" + solveId + "/events";
  }

  private HttpResponse<String> cancel(String solveId) throws Exception {
    return send(request("/api/solves/" + solveId + "/cancellation").POST(BodyPublishers.noBody()));
  }

  private BufferedReader subscribe(String events) throws Exception {
    HttpResponse<InputStream> response =
        HttpClient.newHttpClient().send(request(events).build(), BodyHandlers.ofInputStream());
    return new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8));
  }

  /** The next event of an open stream, or "" once it has completed. */
  private static String nextEvent(BufferedReader stream) throws Exception {
    return CompletableFuture.supplyAsync(
            () -> {
              StringBuilder event = new StringBuilder();
              try {
                for (String line = stream.readLine(); line != null; line = stream.readLine()) {
                  event.append(line).append('\n');
                  if (line.isEmpty()) {
                    break;
                  }
                }
              } catch (IOException e) {
                throw new UncheckedIOException(e);
              }
              return event.toString();
            })
        .get(20, TimeUnit.SECONDS);
  }

  private static JsonNode data(String event, String name) {
    assertThat(event).startsWith("event:" + name + "\ndata: ");
    return JSON.readTree(event.substring(event.indexOf("data: ") + 6).strip());
  }

  private static void awaitCancel(Cancellation cancellation) throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (!cancellation.isCancelled() && System.nanoTime() < deadline) {
      Thread.sleep(10);
    }
  }

  private static SolveResult feasible() {
    Timetable timetable =
        new Timetable(
            List.of(
                new Assignment(new SessionId("L1", 0), new Slot(0, 0), Optional.of("LAB1")),
                new Assignment(new SessionId("L2", 0), new Slot(0, 1), Optional.empty())));
    return new SolveResult(
        SolveStatus.FEASIBLE, Optional.of(timetable), OptionalLong.of(0), Duration.ZERO);
  }
}
