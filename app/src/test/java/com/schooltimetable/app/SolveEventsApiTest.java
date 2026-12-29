package com.schooltimetable.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.schooltimetable.engine.solver.Solver;
import java.net.http.HttpClient;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** A solver held until the client has subscribed, and then failing. */
class SolveEventsApiTest extends ApiTest {

  @MockitoBean private Solver solver;

  @Test
  void deliversFailedToEarlyAndLateSubscribers() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    when(solver.solve(any(), any()))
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
}
