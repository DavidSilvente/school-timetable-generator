package com.schooltimetable.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class SampleApiTest extends ApiTest {

  @Test
  void importsTheCommittedSampleAndSolvesItToAFeasibleTimetable() throws Exception {
    var created = post("/api/problems", Files.readString(Path.of("../samples/ies-pequeno.json")));
    assertThat(created.statusCode()).isEqualTo(201);
    String problemId = tree(created).get("id").asString();

    var started = post("/api/problems/" + problemId + "/solves", "{\"timeLimitSeconds\": 10}");
    String solveId = tree(started).get("solveId").asString();
    String events = get("/api/solves/" + solveId + "/events").body();

    assertThat(events).startsWith("event:finished\ndata: ");
    var finished = JSON.readTree(events.substring(events.indexOf('{')));
    assertThat(finished.get("status").asString()).isIn("OPTIMAL", "FEASIBLE");
    var timetable = tree(get("/api/timetables/" + finished.get("timetableId").asString()));
    assertThat(timetable.get("report").get("feasible").asBoolean()).isTrue();
  }
}
