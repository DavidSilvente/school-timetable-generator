package com.schooltimetable.app;

import static com.schooltimetable.app.ProblemApiTest.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;

class TimetableApiTest extends ApiTest {

  @Test
  void solvesThenNamesTheClashAMoveCreates() throws Exception {
    String problemId = importProblem();
    HttpResponse<String> accepted =
        post("/api/problems/" + problemId + "/solves", "{\"timeLimitSeconds\": 5}");
    assertThat(accepted.statusCode()).isEqualTo(202);
    String events = "/api/solves/" + tree(accepted).get("solveId").asString() + "/events";

    HttpResponse<String> stream = get(events);
    assertThat(stream.statusCode()).isEqualTo(200);
    assertThat(stream.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("text/event-stream");
    JsonNode finished = event(stream, "finished");
    assertThat(finished.get("status").asString()).isIn("OPTIMAL", "FEASIBLE");
    assertThat(finished.get("cancelled").asBoolean()).isFalse();
    assertThat(stream.body()).startsWith("event:progress\n");
    JsonNode progress = event(stream, "progress");
    assertThat(progress.propertyNames()).containsExactly("objective", "solutions", "elapsedMillis");
    assertThat(progress.get("solutions").asInt()).isPositive();
    assertThat(progress.get("elapsedMillis").asLong()).isNotNegative();
    assertThat(finished.get("conflict").isNull()).isTrue();
    assertThat(event(get(events), "finished")).isEqualTo(finished);

    String id = finished.get("timetableId").asString();
    JsonNode timetable = tree(get("/api/timetables/" + id));
    assertThat(timetable.get("id").asString()).isEqualTo(id);
    assertThat(timetable.get("problemId").asString()).isEqualTo(problemId);
    assertThat(timetable.get("solverStatus")).isEqualTo(finished.get("status"));
    assertThat(timetable.get("assignments").size()).isEqualTo(2);
    assertThat(timetable.at("/report/feasible").asBoolean()).isTrue();
    assertThat(timetable.at("/report/violations").size()).isZero();
    assertThat(timetable.at("/report/softScore/total").isNumber()).isTrue();
    assertThat(timetable.at("/report/softScore/byConstraint").propertyNames())
        .containsExactly("GAPS", "SPREAD", "UNDESIRED_SLOTS", "CHANGES");

    JsonNode first = assignment(timetable, "L1");
    assertThat(first.get("roomId").asString()).isEqualTo("LAB1");
    assertThat(assignment(timetable, "L2").get("roomId").isNull()).isTrue();
    int day = first.get("day").asInt();
    int period = first.get("period").asInt();

    HttpResponse<String> moved =
        put(
            "/api/timetables/" + id + "/assignments/L2/0",
            "{\"day\": %d, \"period\": %d, \"roomId\": null}".formatted(day, period));

    assertThat(moved.statusCode()).isEqualTo(200);
    JsonNode after = tree(moved);
    assertThat(after.at("/report/feasible").asBoolean()).isFalse();
    JsonNode violation = after.at("/report/violations/0");
    assertThat(after.at("/report/violations").size()).isEqualTo(1);
    assertThat(violation.get("constraint").asString()).isEqualTo("TEACHER_CLASH");
    assertThat(violation.get("sessions"))
        .isEqualTo(
            JSON.readTree("[{\"lessonId\":\"L1\",\"index\":0},{\"lessonId\":\"L2\",\"index\":0}]"));
    assertThat(violation.get("resourceIds")).isEqualTo(JSON.readTree("[\"T1\"]"));
    assertThat(violation.at("/slot/day").asInt()).isEqualTo(day);
    assertThat(violation.at("/slot/period").asInt()).isEqualTo(period);
    assertThat(tree(get("/api/timetables/" + id))).isEqualTo(after);
  }

  @Test
  void timetablesAreListedNewestFirst() throws Exception {
    String problemId = importProblem();
    String first = solvedTimetable(problemId);
    String second = solvedTimetable(problemId);

    JsonNode list = tree(get("/api/problems/" + problemId + "/timetables"));

    assertThat(list.size()).isEqualTo(2);
    assertThat(list.get(0).get("id").asString()).isEqualTo(second);
    assertThat(list.get(1).get("id").asString()).isEqualTo(first);
    assertThat(list.get(0).get("solverStatus").asString()).isIn("OPTIMAL", "FEASIBLE");
    assertThat(list.get(0).get("createdAt").asString()).endsWith("Z");
  }

  /**
   * Each Teacher has one period of load for one available Slot, and 1A two for two Slots, so every
   * check passes; but both Teachers can only come to the same Slot, where 1A takes one class.
   */
  private static final String BOTH_TEACHERS_ONLY_FIRST_SLOT =
      """
      {
        "name": "IES Imposible",
        "grid": {"days": ["Lunes"],
                 "periods": [{"label": "1ª", "breakAfter": false}, {"label": "2ª", "breakAfter": false}]},
        "teachers": [{"id": "T1", "name": "Ana", "unavailable": [{"day": 0, "period": 1}]},
                     {"id": "T2", "name": "Luis", "unavailable": [{"day": 0, "period": 1}]}],
        "studentSets": [{"id": "1A", "name": "1º ESO A", "size": 25}],
        "rooms": [],
        "subjects": [{"id": "MAT", "name": "Matemáticas"}],
        "lessons": [
          {"id": "L1", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1A"],
           "sessionLengths": [1]},
          {"id": "L2", "subjectId": "MAT", "teacherIds": ["T2"], "studentSetIds": ["1A"],
           "sessionLengths": [1]}
        ]
      }
      """;

  @Test
  void anInfeasibleProblemThatPassesTheChecksFinishesWithAMinimalConflict() throws Exception {
    String problemId = importProblem(BOTH_TEACHERS_ONLY_FIRST_SLOT);
    assertThat(tree(get("/api/problems/" + problemId + "/checks")).get("findings").size()).isZero();

    HttpResponse<String> accepted = post("/api/problems/" + problemId + "/solves", "{}");
    String events = "/api/solves/" + tree(accepted).get("solveId").asString() + "/events";
    JsonNode finished = event(get(events), "finished");

    assertThat(finished.get("status").asString()).isEqualTo("INFEASIBLE");
    assertThat(finished.get("timetableId").isNull()).isTrue();
    assertThat(finished.at("/conflict/minimal").asBoolean()).isTrue();
    // Minimal: without either availability that Teacher takes the second Slot; without a load
    // one class is not placed; without the Class group's clashes both share the first Slot.
    assertThat(finished.at("/conflict/groups").valueStream().toList())
        .containsExactlyInAnyOrder(
            group("TEACHER_AVAILABILITY", "T1"),
            group("TEACHER_AVAILABILITY", "T2"),
            group("LESSON_LOAD", "L1"),
            group("LESSON_LOAD", "L2"),
            group("CLASS_GROUP_CLASHES", "1A"));
    assertThat(event(get(events), "finished")).isEqualTo(finished);
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isZero();
  }

  @Test
  void anInfeasibleRegenerationFinishesWithAConflictNamingThePin() throws Exception {
    String problemId =
        importProblem(
            BOTH_TEACHERS_ONLY_FIRST_SLOT.replace(
                "\"name\": \"Ana\", \"unavailable\": [{\"day\": 0, \"period\": 1}]",
                "\"name\": \"Ana\""));
    String source = solvedTimetable(problemId);
    // Ana's class takes the only Slot Luis has.
    put("/api/problems/" + problemId + "/pins/L1/0", "{\"day\": 0, \"period\": 0}");

    HttpResponse<String> accepted = post("/api/timetables/" + source + "/regenerations", "{}");
    String solveId = tree(accepted).get("solveId").asString();
    JsonNode finished = event(get("/api/solves/" + solveId + "/events"), "finished");

    assertThat(finished.get("status").asString()).isEqualTo("INFEASIBLE");
    assertThat(finished.get("timetableId").isNull()).isTrue();
    assertThat(finished.at("/conflict/groups").valueStream().toList())
        .contains(
            JSON.readTree("{\"kind\": \"PIN\", \"entityId\": \"L1\", \"sessionIndex\": 0}"),
            group("TEACHER_AVAILABILITY", "T2"),
            group("CLASS_GROUP_CLASHES", "1A"));
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(1);
  }

  @Test
  void aSolveWithFailingChecksIsRefusedAndStoresNothing() throws Exception {
    String problemId = importProblem(OVERLOADED_TEACHER);
    String path = "/api/problems/" + problemId + "/solves";

    assertUnsolvable(post(path, "{}"), OVERLOAD_FINDINGS);
    // The request is validated before the Problem is checked.
    assertProblem(
        post(path, "{\"timeLimitSeconds\": 0}"), 400, "Documento no válido", "entre 1 y 120");
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isZero();
  }

  @Test
  void aRegenerationWithClashingPinsIsRefusedAndStoresNothing() throws Exception {
    String problemId = importProblem();
    String source = solvedTimetable(problemId);
    put("/api/problems/" + problemId + "/pins/L1/0", "{\"day\": 0, \"period\": 0}");
    put("/api/problems/" + problemId + "/pins/L2/0", "{\"day\": 0, \"period\": 0}");

    assertUnsolvable(
        post("/api/timetables/" + source + "/regenerations", "{}"),
        """
        [{"check": "PIN_CLASH", "teacherIds": ["T1"], "studentSetIds": [], "roomIds": [],
          "lessonIds": ["L1", "L2"], "blockIds": [],
          "sessions": [{"lessonId": "L1", "index": 0}, {"lessonId": "L2", "index": 0}],
          "roomType": null, "required": null, "available": null,
          "slot": {"day": 0, "period": 0}}]
        """);
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(1);
  }

  private static JsonNode group(String kind, String entityId) {
    return JSON.readTree(
        "{\"kind\": \"%s\", \"entityId\": \"%s\", \"sessionIndex\": null}"
            .formatted(kind, entityId));
  }

  private static void assertUnsolvable(HttpResponse<String> response, String findings) {
    assertProblem(
        response, 422, "El problema no se puede resolver", "Hay comprobaciones que fallan.");
    assertThat(tree(response).get("findings")).isEqualTo(JSON.readTree(findings));
  }

  @Test
  void theSolveBodyIsOptional() throws Exception {
    HttpResponse<String> response =
        send(
            request("/api/problems/" + importProblem() + "/solves")
                .POST(java.net.http.HttpRequest.BodyPublishers.noBody()));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"timeLimitSeconds\": 0} | entre 1 y 120",
        "{\"timeLimitSeconds\": 121} | entre 1 y 120",
        "{\"timeLimitSeconds\": 1.5} | línea 1",
        "{\"limit\": 3} | limit",
        "{ | línea 1",
      })
  void invalidSolveRequestIsRejected(String body, String detail) throws Exception {
    String path = "/api/problems/" + importProblem() + "/solves";

    assertProblem(post(path, body), 400, "Documento no válido", detail);
  }

  @Test
  void unknownResourcesAreNotFound() throws Exception {
    String unknown = UUID.randomUUID().toString();

    assertNotFound(post("/api/problems/" + unknown + "/solves", "{}"), "problema");
    assertNotFound(get("/api/problems/" + unknown + "/timetables"), "problema");
    assertNotFound(get("/api/solves/" + unknown + "/events"), "resolución");
    assertNotFound(get("/api/timetables/" + unknown), "horario");
    assertNotFound(
        put("/api/timetables/" + unknown + "/assignments/L1/0", "{\"day\": 0, \"period\": 0}"),
        "horario");
  }

  @Test
  void theTargetsOfASessionSayWhereItCanGoAndInWhichRoom() throws Exception {
    String path = "/api/timetables/" + solvedTimetable(importProblem(CSV_PROBLEM));
    put(path + "/assignments/L1/0", "{\"day\": 0, \"period\": 0, \"roomId\": \"NOPE\"}");
    // The other Sessions of these Teachers and Class groups stay on Monday.
    put(path + "/assignments/L2/0", "{\"day\": 0, \"period\": 0}");
    put(path + "/assignments/L2/1", "{\"day\": 0, \"period\": 2}");
    String before = get(path).body();

    HttpResponse<String> response = get(path + "/assignments/L1/0/targets");

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode targets = tree(response);
    assertThat(targets.size()).isEqualTo(6);
    assertThat(targets.get(0).propertyNames()).containsExactly("day", "period", "valid", "roomId");
    assertThat(targets.get(4))
        .isEqualTo(
            JSON.readTree("{\"day\": 1, \"period\": 1, \"valid\": true, \"roomId\": \"LAB1\"}"));
    // A Double cannot start in the last Period.
    assertThat(targets.get(5))
        .isEqualTo(
            JSON.readTree("{\"day\": 1, \"period\": 2, \"valid\": false, \"roomId\": null}"));
    assertThat(get(path).body()).isEqualTo(before);
  }

  @Test
  void onlyThePinnedSlotOfAPinnedSessionIsATarget() throws Exception {
    String problemId = importProblem();
    String id = solvedTimetable(problemId);
    put("/api/problems/" + problemId + "/pins/L2/0", "{\"day\": 0, \"period\": 1}");

    JsonNode targets = tree(get("/api/timetables/" + id + "/assignments/L2/0/targets"));

    assertThat(targets.valueStream().filter(t -> t.get("valid").asBoolean()).toList())
        .allMatch(t -> t.get("day").asInt() == 0 && t.get("period").asInt() == 1);
  }

  @Test
  void theTargetsOfAnUnknownTimetableOrSessionAreNotFound() throws Exception {
    String path = "/api/timetables/" + solvedTimetable(importProblem()) + "/assignments/";

    assertNotFound(
        get("/api/timetables/" + UUID.randomUUID() + "/assignments/L1/0/targets"),
        "No existe el horario");
    assertNotFound(get(path + "L9/0/targets"), "No existe la sesión L9#0.");
    assertNotFound(get(path + "L1/1/targets"), "No existe la sesión L1#1.");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "L9/0 | {\"day\": 0, \"period\": 0} | L9#0",
        "L1/1 | {\"day\": 0, \"period\": 0} | L1#1",
        "L1/x | {\"day\": 0, \"period\": 0} | x",
        "L1/0 | {\"day\": 2, \"period\": 0} | fuera de la rejilla",
        "L1/0 | {\"day\": 0, \"period\": 3} | fuera de la rejilla",
        "L1/0 | {\"day\": -1, \"period\": 0} | fuera de la rejilla",
        "L1/0 | {\"period\": 0} | day",
        "L1/0 | {\"day\": 0} | period",
      })
  void invalidMoveIsRejectedAndNotStored(String session, String body, String detail)
      throws Exception {
    String path = "/api/timetables/" + solvedTimetable(importProblem());
    String before = get(path).body();

    HttpResponse<String> response = put(path + "/assignments/" + session, body);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(tree(response).get("detail").asString()).contains(detail);
    assertThat(get(path).body()).isEqualTo(before);
  }

  @Test
  void aMoveToAnUnavailableSlotWithAnUnknownRoomIsStoredAndReported() throws Exception {
    String path = "/api/timetables/" + solvedTimetable(importProblem());

    HttpResponse<String> moved =
        put(path + "/assignments/L1/0", "{\"day\": 0, \"period\": 2, \"roomId\": \"NOPE\"}");

    assertThat(moved.statusCode()).isEqualTo(200);
    assertThat(tree(moved).at("/report/violations").findValuesAsString("constraint"))
        .contains("TEACHER_UNAVAILABLE", "ROOM_TYPE");
    assertThat(assignment(tree(get(path)), "L1").get("roomId").asString()).isEqualTo("NOPE");
  }

  @Test
  void aViolationWithoutSlotHasANullSlot() throws Exception {
    String blockProblem =
        PROBLEM
            .replace(
                "\"unavailable\": [{\"day\": 0, \"period\": 2}]}]",
                "\"unavailable\": [{\"day\": 0, \"period\": 2}]}, {\"id\": \"T2\", \"name\": \"Luis\"}]")
            .replace(
                "\"teacherIds\": [\"T1\"], \"studentSetIds\": [\"1B\"]",
                "\"teacherIds\": [\"T2\"], \"studentSetIds\": [\"1B\"]")
            .replace(
                "  ]\n}",
                "  ],\n  \"blocks\": [{\"id\": \"B1\", \"lessonIds\": [\"L1\", \"L2\"]}]\n}");
    assertThat(blockProblem).contains("\"B1\"", "\"T2\"");
    String path =
        "/api/timetables/"
            + solvedTimetable(tree(post("/api/problems", blockProblem)).get("id").asString());
    JsonNode l1 = assignment(tree(get(path)), "L1");
    int day = 1 - l1.get("day").asInt();

    HttpResponse<String> moved =
        put(
            path + "/assignments/L1/0",
            "{\"day\": " + day + ", \"period\": 0, \"roomId\": \"LAB1\"}");

    assertThat(moved.statusCode()).isEqualTo(200);
    JsonNode block =
        tree(moved)
            .at("/report/violations")
            .valueStream()
            .filter(v -> v.get("constraint").asString().equals("BLOCK_SIMULTANEITY"))
            .findFirst()
            .orElseThrow();
    assertThat(block.has("slot")).isTrue();
    assertThat(block.get("slot").isNull()).isTrue();
  }

  @Test
  void anEventSourceForAnUnknownSolveGetsNotFound() throws Exception {
    HttpResponse<String> response =
        send(
            request("/api/solves/" + UUID.randomUUID() + "/events")
                .header("Accept", "text/event-stream"));

    assertThat(response.statusCode()).isEqualTo(404);
  }

  /** Moving one Session is cheaper than a Gap, so only minimal changes first keeps the Gap. */
  private static final String GAPS_COST_MORE_THAN_A_CHANGE =
      PROBLEM.replace(
          "  ]\n}",
          "  ],\n  \"weights\": {\"gaps\": 5, \"spread\": 1, \"undesiredSlots\": 1,"
              + " \"changes\": 2}\n}");

  @Test
  void withAnUnchangedProblemRegenerationChangesNoSession() throws Exception {
    String problemId = importProblem(GAPS_COST_MORE_THAN_A_CHANGE);
    String source = timetableWithATeacherGap(problemId);
    JsonNode before = tree(get("/api/timetables/" + source));
    assertThat(before.get("basedOn").isNull()).isTrue();
    assertThat(before.at("/report/softScore/byConstraint/GAPS").asInt()).isEqualTo(5);

    String id = regenerate(source);

    JsonNode after = tree(get("/api/timetables/" + id));
    assertThat(id).isNotEqualTo(source);
    assertThat(after.get("problemId").asString()).isEqualTo(problemId);
    assertThat(after.get("basedOn").asString()).isEqualTo(source);
    assertThat(after.get("assignments")).isEqualTo(before.get("assignments"));
    assertThat(after.at("/report/feasible").asBoolean()).isTrue();
    assertThat(after.at("/report/softScore/byConstraint/CHANGES").asInt()).isZero();
    assertThat(tree(get("/api/timetables/" + source))).isEqualTo(before);

    JsonNode list = tree(get("/api/problems/" + problemId + "/timetables"));
    assertThat(list.get(0).get("basedOn").asString()).isEqualTo(source);
    assertThat(list.get(1).has("basedOn")).isTrue();
    assertThat(list.get(1).get("basedOn").isNull()).isTrue();

    HttpResponse<String> moved =
        put("/api/timetables/" + id + "/assignments/L2/0", "{\"day\": 1, \"period\": 1}");
    assertThat(tree(moved).get("basedOn").asString()).isEqualTo(source);
    assertThat(tree(moved).at("/report/softScore/byConstraint/CHANGES").asInt()).isEqualTo(2);
  }

  @Test
  void pinnedSessionsNeverMove() throws Exception {
    String problemId = importProblem(GAPS_COST_MORE_THAN_A_CHANGE);
    String source = timetableWithATeacherGap(problemId);
    // L2 is pinned where L1 is, with the same Teacher: exactly both of them have to change.
    put(
        "/api/problems/" + problemId + "/pins/L2/0",
        "{\"day\": 1, \"period\": 0, \"roomId\": null}");

    JsonNode after = tree(get("/api/timetables/" + regenerate(source)));

    JsonNode pinned = assignment(after, "L2");
    assertThat(pinned.get("day").asInt()).isEqualTo(1);
    assertThat(pinned.get("period").asInt()).isZero();
    JsonNode other = assignment(after, "L1");
    assertThat(other.get("day").asInt() == 1 && other.get("period").asInt() == 0).isFalse();
    assertThat(after.at("/report/feasible").asBoolean()).isTrue();
    assertThat(after.at("/report/softScore/byConstraint/CHANGES").asInt()).isEqualTo(2 * 2);
  }

  @Test
  void onlyThePinnedSessionMovesWhenItsNewSlotIsFree() throws Exception {
    String problemId = importProblem(GAPS_COST_MORE_THAN_A_CHANGE);
    String source = timetableWithATeacherGap(problemId);
    JsonNode l1 = assignment(tree(get("/api/timetables/" + source)), "L1");
    put("/api/problems/" + problemId + "/pins/L2/0", "{\"day\": 0, \"period\": 1}");

    JsonNode after = tree(get("/api/timetables/" + regenerate(source)));

    assertThat(assignment(after, "L1")).isEqualTo(l1);
    assertThat(assignment(after, "L2").get("day").asInt()).isZero();
    assertThat(assignment(after, "L2").get("period").asInt()).isEqualTo(1);
    assertThat(after.at("/report/softScore/byConstraint/CHANGES").asInt()).isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"timeLimitSeconds\": 0} | entre 1 y 120",
        "{\"timeLimitSeconds\": 121} | entre 1 y 120",
        "{\"limit\": 3} | limit",
        "{ | línea 1",
      })
  void invalidRegenerationRequestIsRejected(String body, String detail) throws Exception {
    String problemId = importProblem();
    String source = solvedTimetable(problemId);

    assertProblem(
        post("/api/timetables/" + source + "/regenerations", body),
        400,
        "Documento no válido",
        detail);
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(1);
  }

  @Test
  void theRegenerationBodyIsOptional() throws Exception {
    String source = solvedTimetable(importProblem());

    HttpResponse<String> response =
        send(
            request("/api/timetables/" + source + "/regenerations")
                .POST(java.net.http.HttpRequest.BodyPublishers.noBody()));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
  }

  @Test
  void regeneratingAnUnknownTimetableIsNotFound() throws Exception {
    assertNotFound(
        post("/api/timetables/" + UUID.randomUUID() + "/regenerations", "{}"), "horario");
  }

  @Test
  void aSavedVersionCopiesItsSourceUnderATrimmedName() throws Exception {
    String problemId = importProblem(GAPS_COST_MORE_THAN_A_CHANGE);
    String original = timetableWithATeacherGap(problemId);
    String source = regenerate(original);
    put("/api/timetables/" + source + "/assignments/L2/0", "{\"day\": 1, \"period\": 1}");
    JsonNode before = tree(get("/api/timetables/" + source));
    assertThat(before.get("name").isNull()).isTrue();
    assertThat(before.at("/report/softScore/byConstraint/CHANGES").asInt()).isEqualTo(2);

    HttpResponse<String> created =
        post("/api/timetables/" + source + "/versions", "{\"name\": \"  Borrador 1  \"}");

    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    JsonNode version = tree(created);
    String id = version.get("id").asString();
    assertThat(id).isNotEqualTo(source);
    assertThat(version.get("name").asString()).isEqualTo("Borrador 1");
    for (String field : List.of("problemId", "solverStatus", "assignments", "basedOn", "report")) {
      assertThat(version.get(field)).as(field).isEqualTo(before.get(field));
    }
    assertThat(tree(get("/api/timetables/" + id))).isEqualTo(version);
    assertThat(tree(get("/api/timetables/" + source))).isEqualTo(before);
    JsonNode list = tree(get("/api/problems/" + problemId + "/timetables"));
    assertThat(list.size()).isEqualTo(3);
    assertThat(list.get(0).get("id").asString()).isEqualTo(id);
    assertThat(list.get(0).get("name").asString()).isEqualTo("Borrador 1");
    assertThat(list.get(0).get("createdAt")).isNotEqualTo(list.get(1).get("createdAt"));
    assertThat(list.get(1).has("name")).isTrue();
    assertThat(list.get(1).get("name").isNull()).isTrue();
  }

  @Test
  void aVersionCanBeSavedAgainWithARepeatedNameOfUpToAHundredCharacters() throws Exception {
    String problemId = importProblem();
    String source = solvedTimetable(problemId);
    // Characters are code points: each of these takes two UTF-16 units.
    String name = "😀".repeat(100);

    String first = version(source, " " + name + " ");
    String second = version(first, name);

    assertThat(second).isNotEqualTo(first);
    assertThat(tree(get("/api/timetables/" + second)).get("name").asString()).isEqualTo(name);
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(3);
  }

  static Stream<Arguments> invalidVersionNames() {
    String missing = "Falta el campo obligatorio name.";
    return Stream.of(
        arguments("{}", missing),
        arguments("{\"name\": null}", missing),
        arguments("{\"name\": \"\"}", missing),
        arguments("{\"name\": \"   \"}", missing),
        arguments(
            "{\"name\": \"" + "😀".repeat(101) + "\"}",
            "El nombre no puede tener más de 100 caracteres."));
  }

  @Test
  void aVersionRequestWithoutAValidBodyIsRejectedAndStoresNothing() throws Exception {
    String problemId = importProblem();
    String path = "/api/timetables/" + solvedTimetable(problemId) + "/versions";

    assertProblem(
        send(request(path).POST(java.net.http.HttpRequest.BodyPublishers.noBody())),
        400,
        "Documento no válido",
        "JSON mal formado o incompleto en la línea 1, columna 1.");
    assertProblem(post(path, "{"), 400, "Documento no válido", "línea 1");
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(1);
  }

  @ParameterizedTest
  @MethodSource("invalidVersionNames")
  void anInvalidVersionNameIsRejectedAndStoresNothing(String body, String detail) throws Exception {
    String problemId = importProblem();
    String source = solvedTimetable(problemId);

    HttpResponse<String> response = post("/api/timetables/" + source + "/versions", body);

    assertProblem(response, 400, "Petición no válida", detail);
    assertThat(tree(response).get("detail").asString()).isEqualTo(detail);
    assertThat(tree(get("/api/problems/" + problemId + "/timetables")).size()).isEqualTo(1);
  }

  @Test
  void aSavedVersionCannotBeModified() throws Exception {
    String path = "/api/timetables/" + version(solvedTimetable(importProblem()), "Final");
    String before = get(path).body();

    HttpResponse<String> response = put(path + "/assignments/L2/0", "{\"day\": 0, \"period\": 2}");

    assertProblem(response, 409, "Conflicto", "Las versiones guardadas no se pueden modificar.");
    assertThat(tree(response).get("detail").asString())
        .isEqualTo("Las versiones guardadas no se pueden modificar.");
    assertThat(get(path).body()).isEqualTo(before);
  }

  @Test
  void regeneratingAVersionCreatesAWorkingTimetableBasedOnIt() throws Exception {
    String version = version(solvedTimetable(importProblem()), "Final");

    String id = regenerate(version);

    JsonNode after = tree(get("/api/timetables/" + id));
    assertThat(after.get("basedOn").asString()).isEqualTo(version);
    assertThat(after.get("name").isNull()).isTrue();
    assertThat(
            put("/api/timetables/" + id + "/assignments/L2/0", "{\"day\": 0, \"period\": 0}")
                .statusCode())
        .isEqualTo(200);
  }

  /** Names that need quoting, and Lessons listing Teachers and Student sets out of id order. */
  private static final String CSV_PROBLEM =
      """
      {
        "name": "IES CSV",
        "grid": {"days": ["Lunes", "Martes"],
                 "periods": [{"label": "1ª", "breakAfter": false}, {"label": "2ª", "breakAfter": false},
                             {"label": "3ª", "breakAfter": false}]},
        "teachers": [{"id": "T1", "name": "Ana García"}, {"id": "T2", "name": "Luis \\"Lucho\\" Pérez"},
                     {"id": "T3", "name": "Marta\\rRuiz"}, {"id": "T4", "name": "Eva Gil"}],
        "studentSets": [{"id": "1A", "name": "1º ESO A", "size": 25},
                        {"id": "1B", "name": "1º ESO B", "size": 24},
                        {"id": "1C", "name": "1º ESO C", "size": 23},
                        {"id": "1D", "name": "1º ESO D", "size": 22}],
        "rooms": [{"id": "LAB1", "name": "Laboratorio; planta 1", "capacity": 60, "type": "lab"}],
        "subjects": [{"id": "MAT", "name": "Matemáticas"}, {"id": "LEN", "name": "Lengua"},
                     {"id": "EF", "name": "Educación\\nFísica"}],
        "lessons": [
          {"id": "L1", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1A"],
           "sessionLengths": [2], "roomType": "lab"},
          {"id": "L2", "subjectId": "LEN", "teacherIds": ["T2", "T1"], "studentSetIds": ["1B", "1A"],
           "sessionLengths": [2, 1]},
          {"id": "L4", "subjectId": "EF", "teacherIds": ["T4"], "studentSetIds": ["1D"],
           "sessionLengths": [1]},
          {"id": "L3", "subjectId": "EF", "teacherIds": ["T3"], "studentSetIds": ["1C"],
           "sessionLengths": [1]}
        ]
      }
      """;

  @Test
  void exportsOneSortedCsvLinePerSession() throws Exception {
    String id = solvedTimetable(importProblem(CSV_PROBLEM));
    String path = "/api/timetables/" + id + "/assignments/";
    put(path + "L1/0", "{\"day\": 1, \"period\": 1, \"roomId\": \"LAB1\"}");
    put(path + "L2/1", "{\"day\": 0, \"period\": 0}");
    put(path + "L2/0", "{\"day\": 0, \"period\": 0}");
    put(path + "L4/0", "{\"day\": 0, \"period\": 0}");
    put(path + "L3/0", "{\"day\": 0, \"period\": 0}");
    // Lines end in CRLF; the line feed inside a quoted Subject name is bare.
    String csv =
        """
        \uFEFFDía;Franja;Asignatura;Grupos;Profesores;Aula\r
        Lunes;1ª;"Educación
        Física";1º ESO C;"Marta\rRuiz";\r
        Lunes;1ª;"Educación
        Física";1º ESO D;Eva Gil;\r
        Lunes;1ª – 2ª;Lengua;1º ESO B, 1º ESO A;"Luis ""Lucho"" Pérez, Ana García";\r
        Lunes;1ª;Lengua;1º ESO B, 1º ESO A;"Luis ""Lucho"" Pérez, Ana García";\r
        Martes;2ª – 3ª;Matemáticas;1º ESO A;Ana García;"Laboratorio; planta 1"\r
        """;

    for (String timetable : List.of(id, version(id, "Final"))) {
      HttpResponse<String> response = get("/api/timetables/" + timetable + "/export.csv");

      assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
      assertThat(response.headers().firstValue("Content-Type")).hasValue("text/csv;charset=UTF-8");
      assertThat(response.headers().firstValue("Content-Disposition"))
          .hasValue("attachment; filename=\"horario.csv\"");
      assertThat(response.body()).isEqualTo(csv);
    }
  }

  @Test
  void exportsASessionThatOverflowsTheDayInAnUnknownRoom() throws Exception {
    String id = solvedTimetable(importProblem(CSV_PROBLEM));
    put(
        "/api/timetables/" + id + "/assignments/L1/0",
        "{\"day\": 1, \"period\": 2, \"roomId\": \"NOPE\"}");

    HttpResponse<String> response = get("/api/timetables/" + id + "/export.csv");

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(response.body()).contains("\r\nMartes;3ª;Matemáticas;1º ESO A;Ana García;\r\n");
  }

  @Test
  void exportedNamesThatASpreadsheetWouldReadAsFormulasStartWithAQuote() throws Exception {
    String problem =
        CSV_PROBLEM
            .replace("\"Eva Gil\"", "\"=HYPERLINK(\\\"x\\\")\"")
            .replace("\"1º ESO D\"", "\"@1º ESO D\"")
            .replace("\"Lengua\"", "\"+Lengua\"")
            .replace("\"Laboratorio; planta 1\"", "\"-Laboratorio\"");
    String id = solvedTimetable(importProblem(problem));
    String path = "/api/timetables/" + id + "/assignments/";
    put(path + "L1/0", "{\"day\": 1, \"period\": 1, \"roomId\": \"LAB1\"}");
    put(path + "L4/0", "{\"day\": 0, \"period\": 2}");
    put(path + "L2/1", "{\"day\": 1, \"period\": 0}");

    String csv = get("/api/timetables/" + id + "/export.csv").body();

    assertThat(csv)
        .contains("\r\nLunes;3ª;\"Educación\nFísica\";'@1º ESO D;\"'=HYPERLINK(\"\"x\"\")\";\r\n")
        .contains("\r\nMartes;1ª;'+Lengua;")
        .contains("\r\nMartes;2ª – 3ª;Matemáticas;1º ESO A;Ana García;'-Laboratorio\r\n");
  }

  @Test
  void versionsAndExportsOfAnUnknownTimetableAreNotFound() throws Exception {
    String path = "/api/timetables/" + UUID.randomUUID();

    assertNotFound(post(path + "/versions", "{\"name\": \"Final\"}"), "No existe el horario");
    assertNotFound(get(path + "/export.csv"), "No existe el horario");
  }

  /** Every Soft constraint costs a different amount, so the Penalties are told apart. */
  private static final String PENALTY_PROBLEM =
      """
      {
        "name": "IES Penalizaciones",
        "grid": {"days": ["Lunes", "Martes"],
                 "periods": [{"label": "1ª", "breakAfter": false}, {"label": "2ª", "breakAfter": false},
                             {"label": "3ª", "breakAfter": false}, {"label": "4ª", "breakAfter": false}]},
        "teachers": [{"id": "T1", "name": "Ana", "undesired": [{"day": 0, "period": 0},
                       {"day": 1, "period": 1}, {"day": 1, "period": 2}]},
                     {"id": "T2", "name": "Luis"}],
        "studentSets": [{"id": "1A", "name": "1º ESO A", "size": 25},
                        {"id": "1B", "name": "1º ESO B", "size": 24}],
        "rooms": [],
        "subjects": [{"id": "MAT", "name": "Matemáticas"}],
        "lessons": [
          {"id": "L1", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1A"],
           "sessionLengths": [1, 1]},
          {"id": "L2", "subjectId": "MAT", "teacherIds": ["T2"], "studentSetIds": ["1A"],
           "sessionLengths": [1]},
          {"id": "L3", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1B"],
           "sessionLengths": [2]}
        ],
        "weights": {"gaps": 5, "spread": 3, "undesiredSlots": 2, "changes": 1}
      }
      """;

  @Test
  void theScoreListsEachPenaltyWithItsSessionsByConstraintAndCost() throws Exception {
    String id = knownPenalties(PENALTY_PROBLEM);

    JsonNode timetable = tree(get("/api/timetables/" + id));
    JsonNode score = timetable.at("/report/softScore");

    assertThat(score.propertyNames()).containsExactly("total", "byConstraint", "penalties");
    assertThat(score.get("penalties"))
        .isEqualTo(
            JSON.readTree(
                """
                [{"constraint": "GAPS", "entityKind": "CLASS_GROUP", "entityId": "1A", "day": 0,
                  "count": 1, "cost": 5, "sessions": [{"lessonId": "L1", "index": 0},
                    {"lessonId": "L1", "index": 1}, {"lessonId": "L2", "index": 0}]},
                 {"constraint": "GAPS", "entityKind": "TEACHER", "entityId": "T1", "day": 0,
                  "count": 1, "cost": 5, "sessions": [{"lessonId": "L1", "index": 0},
                    {"lessonId": "L1", "index": 1}]},
                 {"constraint": "SPREAD", "entityKind": "LESSON", "entityId": "L1", "day": 0,
                  "count": 1, "cost": 3, "sessions": [{"lessonId": "L1", "index": 0},
                    {"lessonId": "L1", "index": 1}]},
                 {"constraint": "UNDESIRED_SLOTS", "entityKind": "TEACHER", "entityId": "T1",
                  "day": 1, "count": 2, "cost": 4, "sessions": [{"lessonId": "L3", "index": 0}]},
                 {"constraint": "UNDESIRED_SLOTS", "entityKind": "TEACHER", "entityId": "T1",
                  "day": 0, "count": 1, "cost": 2, "sessions": [{"lessonId": "L1", "index": 0}]},
                 {"constraint": "CHANGES", "entityKind": "SESSION", "entityId": "L3#0",
                  "day": null, "count": 1, "cost": 1,
                  "sessions": [{"lessonId": "L3", "index": 0}]}]
                """));
    assertThat(score.get("total").asInt()).isEqualTo(20);
    assertThat(score.get("byConstraint"))
        .isEqualTo(
            JSON.readTree("{\"GAPS\": 10, \"SPREAD\": 3, \"UNDESIRED_SLOTS\": 6, \"CHANGES\": 1}"));
    assertThat(tree(get("/api/timetables/" + version(id, "Final"))).at("/report/softScore"))
        .isEqualTo(score);
  }

  @Test
  void aConstraintWithZeroWeightHasNoPenalties() throws Exception {
    String id =
        knownPenalties(
            PENALTY_PROBLEM.replace(
                "\"spread\": 3, \"undesiredSlots\": 2, \"changes\": 1",
                "\"spread\": 0, \"undesiredSlots\": 2, \"changes\": 0"));

    JsonNode score = tree(get("/api/timetables/" + id)).at("/report/softScore");

    assertThat(score.get("penalties").findValuesAsString("constraint"))
        .containsExactly("GAPS", "GAPS", "UNDESIRED_SLOTS", "UNDESIRED_SLOTS");
    assertThat(score.get("total").asInt()).isEqualTo(16);
  }

  /** A regeneration moved to known Slots, one Session away from its Reference. */
  private String knownPenalties(String problem) throws IOException, InterruptedException {
    String source = solvedTimetable(importProblem(problem));
    place(source, 0);
    String id = regenerate(source);
    place(id, 1);
    return id;
  }

  private void place(String id, int doubleStart) throws IOException, InterruptedException {
    String path = "/api/timetables/" + id + "/assignments/";
    put(path + "L1/0", "{\"day\": 0, \"period\": 0}");
    put(path + "L1/1", "{\"day\": 0, \"period\": 2}");
    put(path + "L2/0", "{\"day\": 0, \"period\": 3}");
    put(path + "L3/0", "{\"day\": 1, \"period\": " + doubleStart + "}");
  }

  private String version(String timetableId, String name) throws IOException, InterruptedException {
    HttpResponse<String> created =
        post(
            "/api/timetables/" + timetableId + "/versions",
            JSON.writeValueAsString(Map.of("name", name)));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return tree(created).get("id").asString();
  }

  private String importProblem(String document) throws IOException, InterruptedException {
    return tree(post("/api/problems", document)).get("id").asString();
  }

  /** A solved Timetable moved to a worse one: the Teacher waits a Period between the two. */
  private String timetableWithATeacherGap(String problemId)
      throws IOException, InterruptedException {
    String id = solvedTimetable(problemId);
    String path = "/api/timetables/" + id + "/assignments/";
    put(path + "L1/0", "{\"day\": 1, \"period\": 0, \"roomId\": \"LAB1\"}");
    put(path + "L2/0", "{\"day\": 1, \"period\": 2}");
    return id;
  }

  private String regenerate(String timetableId) throws IOException, InterruptedException {
    HttpResponse<String> accepted =
        post("/api/timetables/" + timetableId + "/regenerations", "{\"timeLimitSeconds\": 5}");
    assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(202);
    String solveId = tree(accepted).get("solveId").asString();
    return event(get("/api/solves/" + solveId + "/events"), "finished")
        .get("timetableId")
        .asString();
  }

  private JsonNode solve(String problemId) throws IOException, InterruptedException {
    String solveId =
        tree(post("/api/problems/" + problemId + "/solves", "{\"timeLimitSeconds\": 5}"))
            .get("solveId")
            .asString();
    return event(get("/api/solves/" + solveId + "/events"), "finished");
  }

  private String solvedTimetable(String problemId) throws IOException, InterruptedException {
    return solve(problemId).get("timetableId").asString();
  }

  private static JsonNode assignment(JsonNode timetable, String lessonId) {
    return timetable
        .get("assignments")
        .valueStream()
        .filter(a -> a.get("lessonId").asString().equals(lessonId))
        .findFirst()
        .orElseThrow();
  }

  private static void assertNotFound(HttpResponse<String> response, String detail) {
    assertProblem(response, 404, "No encontrado", detail);
  }

  /** The last event of that name in a complete stream: progress events, then the final one. */
  static JsonNode event(HttpResponse<String> stream, String name) {
    assertThat(stream.body()).endsWith("\n\n");
    List<String> events = List.of(stream.body().split("\n\n"));
    assertThat(events.subList(0, events.size() - 1))
        .allMatch(e -> e.startsWith("event:progress\n"));
    String event =
        events.reversed().stream()
            .filter(e -> e.startsWith("event:" + name + "\n"))
            .findFirst()
            .orElseThrow();
    return JSON.readTree(event.substring(event.indexOf("data:") + 5));
  }
}
