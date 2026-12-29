package com.schooltimetable.app;

import static com.schooltimetable.app.ProblemApiTest.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Body size, waiting solves and how long an ended solve is remembered. */
class RequestLimitsApiTest extends ApiTest {

  private static final int LIMIT = 5 * 1024 * 1024;
  private static final String TOO_LARGE = "La petición supera el tamaño máximo de 5 MB.";
  private static final String QUEUE_FULL =
      "Hay demasiadas resoluciones en espera. Inténtalo más tarde.";

  @MockitoBean private Solver solver;
  @MockitoBean private Clock clock;

  private volatile Instant now = Instant.parse("2026-01-01T00:00:00Z");

  // One permit lets one run of the solver return.
  private final Semaphore runs = new Semaphore(0);
  private volatile boolean failNext;
  private final List<String> started = new ArrayList<>();

  @BeforeEach
  void script() {
    when(clock.instant()).thenAnswer(call -> now);
    when(solver.solve(any(), any(), any(), any()))
        .thenAnswer(call -> {
          runs.tryAcquire(30, TimeUnit.SECONDS);
          if (failNext) {
            failNext = false;
            throw new IllegalStateException("boom");
          }
          return feasible();
        });
  }

  @AfterEach
  void drain() throws Exception {
    runs.release(1000);
    for (String solveId : started) {
      get(events(solveId));
    }
  }

  @Test
  void rejectsADeclaredBodyOverTheLimit() throws Exception {
    int before = problemCount();

    assertTooLarge(importBody(BodyPublishers.ofByteArray(document(LIMIT + 1))));

    assertThat(problemCount()).isEqualTo(before);
  }

  /** Too much to fit the socket buffers: the answer must still reach the sender. */
  @Test
  void answersASenderOfAVeryLargeBody() throws Exception {
    assertTooLarge(importBody(BodyPublishers.ofByteArray(document(LIMIT * 8))));
  }

  @Test
  void stopsReadingAnEndlessBodyAndClosesTheConnection() throws Exception {
    long megabyte = 1024 * 1024;
    AtomicLong sent = new AtomicLong();
    try (Socket socket = new Socket("localhost", request("/").build().uri().getPort())) {
      socket.setSoTimeout(20_000);
      OutputStream out = socket.getOutputStream();
      out.write(
          """
          POST /api/problems HTTP/1.1
          Host: localhost
          Content-Type: application/json
          Content-Length: 100000000000

          """
              .replace("\n", "\r\n")
              .getBytes(StandardCharsets.US_ASCII));
      // Its own thread: a write has no timeout, closing the socket is what ends a blocked one.
      Thread sender =
          Thread.ofVirtual()
              .start(() -> {
                byte[] chunk = new byte[64 * 1024];
                try {
                  while (sent.get() < 128 * megabyte) {
                    out.write(chunk);
                    sent.addAndGet(chunk.length);
                  }
                } catch (IOException e) {
                  // The server closed the connection.
                }
              });
      BufferedReader in =
          new BufferedReader(
              new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
      List<String> head = new ArrayList<>();
      boolean reset = false;
      try {
        for (String line = in.readLine(); line != null && !line.isEmpty(); line = in.readLine()) {
          head.add(line.toLowerCase(Locale.ROOT));
        }
      } catch (SocketException e) {
        // Some TCP stacks answer the unread rest with a reset that discards the received answer.
        reset = true;
      }

      if (!reset) {
        assertThat(head).first().asString().startsWith("http/1.1 413");
        assertThat(head).contains("connection: close");
      }
      assertThat(sender.join(Duration.ofSeconds(20))).isTrue();
    }
    // 64 MB read before the answer; beyond that only what Tomcat and the socket buffers take.
    assertThat(sent.get()).isBetween(64 * megabyte, 80 * megabyte);
  }

  @Test
  void rejectsAChunkedBodyOverTheLimit() throws Exception {
    int before = problemCount();

    assertTooLarge(importBody(chunked(document(LIMIT + 1))));

    assertThat(problemCount()).isEqualTo(before);
  }

  @Test
  void acceptsADeclaredBodyOfExactlyTheLimit() throws Exception {
    assertThat(importBody(BodyPublishers.ofByteArray(document(LIMIT))).statusCode()).isEqualTo(201);
  }

  @Test
  void acceptsAChunkedBodyOfExactlyTheLimit() throws Exception {
    HttpResponse<String> response = importBody(chunked(document(LIMIT)));

    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(tree(response).get("name").asString()).isEqualTo("IES Ejemplo");
  }

  @Test
  void anOversizedSolveRequestStartsNoSolve() throws Exception {
    String path = "/api/problems/" + importProblem() + "/solves";
    byte[] body = new byte[LIMIT + 1];
    Arrays.fill(body, (byte) ' ');

    assertTooLarge(
        send(
            request(path)
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofByteArray(body))));
    verifyNoInteractions(solver);
  }

  @Test
  void rejectsAnEleventhWaitingSolveOrRegeneration() throws Exception {
    String problemId = importProblem();
    String source = storedTimetable(problemId);
    fillQueue(problemId);
    int timetables = tree(get("/api/problems/" + problemId + "/timetables")).size();

    assertQueueFull(startSolve(problemId));
    assertQueueFull(post("/api/timetables/" + source + "/regenerations", "{}"));
    // The other rejections come first.
    assertThat(startSolve("00000000-0000-0000-0000-000000000000").statusCode()).isEqualTo(404);
    assertThat(
            post("/api/problems/" + problemId + "/solves", "{\"timeLimitSeconds\": 0}")
                .statusCode())
        .isEqualTo(400);
    String overloaded = tree(post("/api/problems", OVERLOADED_TEACHER)).get("id").asString();
    assertThat(startSolve(overloaded).statusCode()).isEqualTo(422);
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size())
        .isEqualTo(timetables);

    drain();
    // The stored source, the running solve and the ten that waited.
    verify(solver, times(12)).solve(any(), any(), any(), any());
  }

  @Test
  void aCancelledQueuedSolveFreesItsPlace() throws Exception {
    String problemId = importProblem();
    fillQueue(problemId);

    assertThat(cancel(started.get(5)).statusCode()).isEqualTo(204);
    assertThat(cancel(started.get(5)).statusCode()).isEqualTo(204);

    accepted(problemId);
    assertQueueFull(startSolve(problemId));
  }

  @Test
  void aFinishedOrFailedSolveLetsTheNextOneStartAndFreesItsPlace() throws Exception {
    String problemId = importProblem();
    fillQueue(problemId);

    runs.release();
    get(events(started.get(0)));
    verify(solver, timeout(20_000).times(2)).solve(any(), any(), any(), any());
    accepted(problemId);
    assertQueueFull(startSolve(problemId));

    failNext = true;
    runs.release();
    assertThat(get(events(started.get(1))).body()).startsWith("event:failed");
    verify(solver, timeout(20_000).times(3)).solve(any(), any(), any(), any());
    accepted(problemId);
    assertQueueFull(startSolve(problemId));
  }

  @Test
  void forgetsAnEndedSolveAfterOneHour() throws Exception {
    String problemId = importProblem();
    runs.release();
    String finished = accepted(problemId);
    final String timetableId = timetableId(finished);
    failNext = true;
    runs.release();
    String failed = accepted(problemId);
    get(events(failed));
    String running = accepted(problemId);
    String cancelled = accepted(problemId);
    cancel(cancelled);
    get(events(cancelled));

    now = now.plus(Duration.ofHours(1).minusMillis(1));
    for (String solveId : List.of(finished, failed, cancelled)) {
      assertThat(get(events(solveId)).statusCode()).isEqualTo(200);
      assertThat(cancel(solveId).statusCode()).isEqualTo(204);
    }

    now = now.plusMillis(1);
    for (String solveId : List.of(finished, failed, cancelled)) {
      String unknown = "No existe la resolución " + solveId + ".";
      assertProblem(get(events(solveId)), 404, "No encontrado", unknown);
      assertProblem(cancel(solveId), 404, "No encontrado", unknown);
      started.remove(solveId);
    }
    assertThat(get("/api/timetables/" + timetableId).statusCode()).isEqualTo(200);
    assertThat(cancel(running).statusCode()).isEqualTo(204);
  }

  @Test
  void neverForgetsARunningOrQueuedSolve() throws Exception {
    String problemId = importProblem();
    String running = accepted(problemId);
    String queued = accepted(problemId);

    now = now.plus(Duration.ofDays(2));
    String later = accepted(problemId);

    runs.release(3);
    for (String solveId : List.of(running, queued, later)) {
      assertThat(get(events(solveId)).body()).startsWith("event:finished");
    }
  }

  /** One solve running and ten waiting. */
  private void fillQueue(String problemId) throws Exception {
    int before = solverRuns();
    accepted(problemId);
    verify(solver, timeout(20_000).times(before + 1)).solve(any(), any(), any(), any());
    for (int i = 0; i < 10; i++) {
      accepted(problemId);
    }
  }

  private int solverRuns() {
    return mockingDetails(solver).getInvocations().size();
  }

  private String storedTimetable(String problemId) throws Exception {
    runs.release();
    String timetableId = timetableId(accepted(problemId));
    started.clear();
    return timetableId;
  }

  private String timetableId(String solveId) throws Exception {
    String event = get(events(solveId)).body();
    return JSON.readTree(event.substring(event.indexOf("data: ") + 6).strip())
        .get("timetableId")
        .asString();
  }

  private HttpResponse<String> startSolve(String problemId) throws Exception {
    return post("/api/problems/" + problemId + "/solves", "{}");
  }

  private String accepted(String problemId) throws Exception {
    HttpResponse<String> response = startSolve(problemId);
    assertThat(response.statusCode()).isEqualTo(202);
    String solveId = tree(response).get("solveId").asString();
    started.add(solveId);
    return solveId;
  }

  private static String events(String solveId) {
    return "/api/solves/" + solveId + "/events";
  }

  private HttpResponse<String> cancel(String solveId) throws Exception {
    return send(request("/api/solves/" + solveId + "/cancellation").POST(BodyPublishers.noBody()));
  }

  private static void assertQueueFull(HttpResponse<String> response) {
    assertProblem(response, 429, "Demasiadas peticiones", QUEUE_FULL);
    assertThat(tree(response).has("solveId")).isFalse();
  }

  private static void assertTooLarge(HttpResponse<String> response) {
    assertProblem(response, 413, "Petición demasiado grande", TOO_LARGE);
  }

  private HttpResponse<String> importBody(BodyPublisher body) throws Exception {
    return send(request("/api/problems").header("Content-Type", "application/json").POST(body));
  }

  private static BodyPublisher chunked(byte[] body) {
    return BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body));
  }

  /** A valid Problem padded with spaces to the given number of bytes. */
  private static byte[] document(int size) {
    byte[] problem = PROBLEM.getBytes(StandardCharsets.UTF_8);
    byte[] body = Arrays.copyOf(problem, size);
    Arrays.fill(body, problem.length, size, (byte) ' ');
    return body;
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
