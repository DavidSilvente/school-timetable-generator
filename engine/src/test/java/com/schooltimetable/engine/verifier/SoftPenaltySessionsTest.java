package com.schooltimetable.engine.verifier;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.Timetable;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The Sessions that cause each Penalty (formalization §4). */
class SoftPenaltySessionsTest {

  /** Sessions per Penalty, keyed "kind id day", in Penalty order. */
  private static Map<String, List<SessionId>> causes(
      ProblemBuilder builder, Assignment... assignments) {
    SoftScore score =
        TimetableVerifier.verify(builder.build(), new Timetable(List.of(assignments))).softScore();
    Map<String, List<SessionId>> causes = new LinkedHashMap<>();
    for (SoftPenalty p : score.penalties()) {
      causes.put(
          p.entityKind() + " " + p.entityId() + " " + p.day().orElse(null), score.sessionsOf(p));
    }
    return causes;
  }

  private static List<SessionId> sessions(String... ids) {
    return Arrays.stream(ids)
        .map(id -> id.split("#"))
        .map(parts -> new SessionId(parts[0], Integer.parseInt(parts[1])))
        .toList();
  }

  @Test
  void aGapIsCausedByEverySessionOfTheTeacherOrClassGroupOnThatDay() {
    var builder =
        problem()
            .teacher("T1")
            .teacher("T2")
            .classGroup("G1", 30)
            .classGroup("G2", 30)
            .subgroup("G1-fr", 15, "G1", "language")
            .lesson("L1", "T1", "G1", 2, 1)
            .lesson("L2", "T2", "G1-fr", 1)
            .lesson("L3", "T1", "G2", 1)
            .weights(1, 0, 0, 0);

    assertThat(
            causes(
                builder,
                at("L1", 0, 0, 0),
                at("L2", 0, 0, 3),
                at("L3", 0, 0, 4),
                at("L1", 1, 1, 0)))
        .containsExactly(
            Map.entry("TEACHER T1 0", sessions("L1#0", "L3#0")),
            Map.entry("CLASS_GROUP G1 0", sessions("L1#0", "L2#0")));
  }

  @Test
  void aSpreadPenaltyIsCausedByTheSessionsOfTheLessonOnThatDay() {
    var builder =
        problem()
            .teacher("T1")
            .classGroup("G1", 30)
            .lesson("L1", "T1", "G1", 1, 1, 1)
            .lesson("L2", "T1", "G1", 1)
            .weights(0, 1, 0, 0);

    assertThat(
            causes(
                builder,
                at("L1", 0, 0, 0),
                at("L1", 1, 1, 0),
                at("L1", 2, 0, 1),
                at("L2", 0, 0, 2)))
        .containsExactly(Map.entry("LESSON L1 0", sessions("L1#0", "L1#2")));
  }

  @Test
  void anUndesiredSlotPenaltyIsCausedByTheSessionsOccupyingUndesiredPeriods() {
    var builder =
        problem()
            .teacher(new Teacher("T1", "T1", Set.of(), Set.of(new Slot(0, 1), new Slot(0, 2))))
            .classGroup("G1", 30)
            .lesson("L1", "T1", "G1", 2, 1, 1)
            .weights(0, 0, 1, 0);

    // The Double covers both undesired Periods and is listed once.
    assertThat(causes(builder, at("L1", 0, 0, 1), at("L1", 1, 0, 0), at("L1", 2, 1, 1)))
        .containsExactly(Map.entry("TEACHER T1 0", sessions("L1#0")));
  }

  @Test
  void aChangeIsCausedByTheChangedSession() {
    var builder =
        problem()
            .teacher("T1")
            .classGroup("G1", 30)
            .lesson("L1", "T1", "G1", 1, 1)
            .reference(at("L1", 0, 0, 0), at("L1", 1, 1, 0))
            .weights(0, 0, 0, 1);

    assertThat(causes(builder, at("L1", 0, 0, 0), at("L1", 1, 1, 1)))
        .containsExactly(Map.entry("SESSION L1#1 null", sessions("L1#1")));
  }
}
