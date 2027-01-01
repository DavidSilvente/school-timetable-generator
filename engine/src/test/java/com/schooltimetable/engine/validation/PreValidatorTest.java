package com.schooltimetable.engine.validation;

import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** One positive example per Check (S3). */
class PreValidatorTest {

  @Test
  void teacherOverload() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 3))
            .teacher(unavailable("T", new Slot(0, 0)))
            .classGroup("A", 20)
            .classGroup("B", 20)
            .lesson("L1", "T", "A", 1, 1)
            .lesson("L2", "T", "B", 1);

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.TEACHER_OVERLOAD).teachers("T").numbers(3, 2).finding());
  }

  @Test
  void classGroupOverloadIsCountedPerCohort() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 2))
            .teacher("T1")
            .teacher("T2")
            .teacher("T3")
            .classGroup("A", 20)
            .subgroup("A-fr", 10, "A", "language")
            .subgroup("A-de", 10, "A", "language")
            .subgroup("A-lab", 10, "A", "lab")
            .lesson("L1", "T1", "A", 1)
            .lesson("L2", "T2", "A-fr", 1)
            .lesson("L3", "T3", "A-lab", 1);

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.CLASS_GROUP_OVERLOAD)
                .studentSets("A", "A-lab", "A-fr")
                .numbers(3, 2)
                .finding());
  }

  @Test
  void teacherDoubles() {
    // Break after the 3rd Period: without the 2nd, only (3,4) of 0-based Periods is a pair.
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 6))
            .teacher(unavailable("T", new Slot(0, 1)))
            .classGroup("A", 20)
            .classGroup("B", 20)
            .lesson("L1", "T", "A", 2)
            .lesson("L2", "T", "B", 2);

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(new Expected(Check.TEACHER_DOUBLES).teachers("T").numbers(2, 1).finding());
  }

  @Test
  void classGroupDoubles() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 3))
            .teacher("T1")
            .teacher("T2")
            .classGroup("A", 20)
            .lesson("L1", "T1", "A", 2)
            .lesson("L2", "T2", "A", 2);

    assertThat(PreValidator.check(builder.build()))
        .contains(new Expected(Check.CLASS_GROUP_DOUBLES).studentSets("A").numbers(2, 1).finding())
        .extracting(Finding::check)
        .containsExactly(Check.CLASS_GROUP_OVERLOAD, Check.CLASS_GROUP_DOUBLES);
  }

  @Test
  void roomTypeMissing() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .lesson("L", List.of("T"), List.of("A"), List.of(1), "lab");

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.ROOM_TYPE_MISSING).lessons("L").roomType("lab").finding());
  }

  @Test
  void roomCapacityMissing() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .classGroup("B", 15)
            .room("R1", 25, "lab")
            .room("R2", 30, "lab")
            .lesson("L", List.of("T"), List.of("B", "A"), List.of(1), "lab");

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.ROOM_CAPACITY_MISSING)
                .studentSets("A", "B")
                .lessons("L")
                .roomType("lab")
                .numbers(35, 30)
                .finding());
  }

  @Test
  void roomTypeOverload() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 2))
            .teacher("T1")
            .teacher("T2")
            .classGroup("A", 20)
            .classGroup("B", 20)
            .room("R", 30, "lab")
            .lesson("L1", List.of("T1"), List.of("A"), List.of(1, 1), "lab")
            .lesson("L2", List.of("T2"), List.of("B"), List.of(1), "lab");

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.ROOM_TYPE_OVERLOAD)
                .rooms("R")
                .roomType("lab")
                .numbers(3, 2)
                .finding());
  }

  @Test
  void roomTypeMissingForASecondRole() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("G", 30, "gym")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym", "court"));

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.ROOM_TYPE_MISSING).lessons("L").roomType("court").finding());
  }

  @Test
  void roomTypeOverloadCountsEveryRole() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 1))
            .teacher("T")
            .classGroup("A", 20)
            .room("G", 30, "gym")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym", "gym"));

    // Too few Rooms for one Session, and too few Room-Slots over the week.
    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.ROOM_TYPE_OVERLOAD)
                .rooms("G")
                .lessons("L")
                .roomType("gym")
                .numbers(2, 1)
                .finding(),
            new Expected(Check.ROOM_TYPE_OVERLOAD)
                .rooms("G")
                .roomType("gym")
                .numbers(2, 1)
                .finding());
  }

  @Test
  void roomTypeOverloadWithinOneSessionOfALesson() {
    // G2 is too small for the audience, so both roles are left with G1.
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("G1", 30, "gym")
            .room("G2", 10, "gym")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym", "gym"));

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.ROOM_TYPE_OVERLOAD)
                .rooms("G1")
                .lessons("L")
                .roomType("gym")
                .numbers(2, 1)
                .finding());
  }

  @Test
  void pinWithOneRoomInTwoRoles() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("G1", 30, "gym")
            .room("G2", 30, "gym")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym", "gym"))
            .pinRooms("L", 0, 0, 0, "G1", "G1");

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.PIN_ROOM_INVALID)
                .rooms("G1")
                .lessons("L")
                .sessions(new SessionId("L", 0))
                .roomType("gym")
                .finding());
  }

  @Test
  void pinRoomOfTheSecondRoleIsCheckedAgainstItsType() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("G", 30, "gym")
            .room("C", 30, "court")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("court", "gym"))
            .pinRooms("L", 0, 0, 0, null, "C");

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.PIN_ROOM_INVALID)
                .rooms("C")
                .lessons("L")
                .sessions(new SessionId("L", 0))
                .roomType("gym")
                .finding());
  }

  @Test
  void sessionWithoutStart() {
    // No Period is free for both Teachers, though each keeps one.
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 2))
            .teacher(unavailable("T1", new Slot(0, 0)))
            .teacher(unavailable("T2", new Slot(0, 1)))
            .classGroup("A", 20)
            .lesson("L", List.of("T2", "T1"), List.of("A"), List.of(1));

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.SESSION_WITHOUT_START)
                .teachers("T1", "T2")
                .lessons("L")
                .sessions(new SessionId("L", 0))
                .finding());
  }

  @Test
  void blockWithoutCommonStart() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 2))
            .teacher(unavailable("T1", new Slot(0, 0)))
            .teacher(unavailable("T2", new Slot(0, 1)))
            .classGroup("A", 20)
            .subgroup("A-fr", 10, "A", "language")
            .subgroup("A-de", 10, "A", "language")
            .lesson("FR", "T1", "A-fr", 1)
            .lesson("DE", "T2", "A-de", 1)
            .block("B", "FR", "DE");

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.BLOCK_WITHOUT_COMMON_START)
                .teachers("T1", "T2")
                .lessons("DE", "FR")
                .blocks("B")
                .sessions(new SessionId("DE", 0), new SessionId("FR", 0))
                .finding());
  }

  @Test
  void pinUnavailable() {
    ProblemBuilder builder =
        problem()
            .teacher(unavailable("T", new Slot(1, 1)))
            .classGroup("A", 20)
            .lesson("L", "T", "A", 2)
            .pin("L", 0, 1, 0);

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.PIN_UNAVAILABLE)
                .teachers("T")
                .lessons("L")
                .sessions(new SessionId("L", 0))
                .slot(1, 1)
                .finding());
  }

  @Test
  void pinDoesNotFit() {
    ProblemBuilder builder =
        problem().teacher("T").classGroup("A", 20).lesson("L", "T", "A", 2).pin("L", 0, 1, 2);

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.PIN_DOES_NOT_FIT)
                .lessons("L")
                .sessions(new SessionId("L", 0))
                .slot(1, 2)
                .finding());
  }

  @Test
  void pinRoomOfWrongTypeOrTooSmall() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("GYM", 30, "gym")
            .room("SMALL", 10, "lab")
            .room("LAB", 30, "lab")
            .lesson("L", List.of("T"), List.of("A"), List.of(1, 1), "lab")
            .pin("L", 1, 1, 0, "SMALL")
            .pin("L", 0, 0, 0, "GYM");

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            new Expected(Check.PIN_ROOM_INVALID)
                .rooms("GYM")
                .lessons("L")
                .sessions(new SessionId("L", 0))
                .roomType("lab")
                .finding(),
            new Expected(Check.PIN_ROOM_INVALID)
                .rooms("SMALL")
                .lessons("L")
                .sessions(new SessionId("L", 1))
                .roomType("lab")
                .numbers(20, 10)
                .finding());
  }

  @Test
  void pinClashNamesEachSharedResource() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .subgroup("A-fr", 10, "A", "language")
            .room("R", 30, "lab")
            .lesson("L1", List.of("T"), List.of("A"), List.of(2), "lab")
            .lesson("L2", List.of("T"), List.of("A-fr"), List.of(1), "lab")
            .pin("L2", 0, 0, 1, "R")
            .pin("L1", 0, 0, 0, "R");
    Expected clash =
        new Expected(Check.PIN_CLASH)
            .lessons("L1", "L2")
            .sessions(new SessionId("L1", 0), new SessionId("L2", 0))
            .slot(0, 1);

    assertThat(PreValidator.check(builder.build()))
        .containsExactly(
            clash.teachers("T").finding(),
            clash.teachers().studentSets("A", "A-fr").finding(),
            clash.studentSets().rooms("R").finding());
  }

  private static TimeGrid grid(int days, int periods) {
    TimeGrid full = ProblemBuilder.defaultGrid();
    List<Period> rows = full.periods().subList(0, periods);
    return new TimeGrid(full.days().subList(0, days), rows);
  }

  private static Teacher unavailable(String id, Slot... slots) {
    return new Teacher(id, id, new HashSet<>(List.of(slots)), Set.of());
  }

  private record Expected(
      Check check,
      List<String> teacherIds,
      List<String> studentSetIds,
      List<String> roomIds,
      List<String> lessonIds,
      List<String> blockIds,
      List<SessionId> sessionIds,
      Optional<String> type,
      OptionalInt required,
      OptionalInt available,
      Optional<Slot> at) {

    Expected(Check check) {
      this(
          check,
          List.of(),
          List.of(),
          List.of(),
          List.of(),
          List.of(),
          List.of(),
          Optional.empty(),
          OptionalInt.empty(),
          OptionalInt.empty(),
          Optional.empty());
    }

    Finding finding() {
      return new Finding(
          check,
          teacherIds,
          studentSetIds,
          roomIds,
          lessonIds,
          blockIds,
          sessionIds,
          type,
          required,
          available,
          at);
    }

    Expected teachers(String... ids) {
      return new Expected(
          check,
          List.of(ids),
          studentSetIds,
          roomIds,
          lessonIds,
          blockIds,
          sessionIds,
          type,
          required,
          available,
          at);
    }

    Expected studentSets(String... ids) {
      return new Expected(
          check,
          teacherIds,
          List.of(ids),
          roomIds,
          lessonIds,
          blockIds,
          sessionIds,
          type,
          required,
          available,
          at);
    }

    Expected rooms(String... ids) {
      return new Expected(
          check,
          teacherIds,
          studentSetIds,
          List.of(ids),
          lessonIds,
          blockIds,
          sessionIds,
          type,
          required,
          available,
          at);
    }

    Expected lessons(String... ids) {
      return new Expected(
          check,
          teacherIds,
          studentSetIds,
          roomIds,
          List.of(ids),
          blockIds,
          sessionIds,
          type,
          required,
          available,
          at);
    }

    Expected blocks(String... ids) {
      return new Expected(
          check,
          teacherIds,
          studentSetIds,
          roomIds,
          lessonIds,
          List.of(ids),
          sessionIds,
          type,
          required,
          available,
          at);
    }

    Expected sessions(SessionId... ids) {
      return new Expected(
          check,
          teacherIds,
          studentSetIds,
          roomIds,
          lessonIds,
          blockIds,
          List.of(ids),
          type,
          required,
          available,
          at);
    }

    Expected roomType(String value) {
      return new Expected(
          check,
          teacherIds,
          studentSetIds,
          roomIds,
          lessonIds,
          blockIds,
          sessionIds,
          Optional.of(value),
          required,
          available,
          at);
    }

    Expected numbers(int needed, int free) {
      return new Expected(
          check,
          teacherIds,
          studentSetIds,
          roomIds,
          lessonIds,
          blockIds,
          sessionIds,
          type,
          OptionalInt.of(needed),
          OptionalInt.of(free),
          at);
    }

    Expected slot(int day, int period) {
      return new Expected(
          check,
          teacherIds,
          studentSetIds,
          roomIds,
          lessonIds,
          blockIds,
          sessionIds,
          type,
          required,
          available,
          Optional.of(new Slot(day, period)));
    }
  }
}
