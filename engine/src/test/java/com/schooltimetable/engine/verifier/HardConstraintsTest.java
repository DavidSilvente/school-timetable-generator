package com.schooltimetable.engine.verifier;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.atRooms;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static com.schooltimetable.engine.verifier.HardConstraint.BLOCK_SIMULTANEITY;
import static com.schooltimetable.engine.verifier.HardConstraint.PIN;
import static com.schooltimetable.engine.verifier.HardConstraint.ROOM_CAPACITY;
import static com.schooltimetable.engine.verifier.HardConstraint.ROOM_CLASH;
import static com.schooltimetable.engine.verifier.HardConstraint.ROOM_TYPE;
import static com.schooltimetable.engine.verifier.HardConstraint.SESSION_ASSIGNMENT;
import static com.schooltimetable.engine.verifier.HardConstraint.SESSION_FIT;
import static com.schooltimetable.engine.verifier.HardConstraint.STUDENT_CLASH;
import static com.schooltimetable.engine.verifier.HardConstraint.TEACHER_CLASH;
import static com.schooltimetable.engine.verifier.HardConstraint.TEACHER_UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.Timetable;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HardConstraintsTest {

  private static ProblemBuilder base() {
    return problem()
        .teacher("T1")
        .teacher("T2")
        .teacher("T3")
        .classGroup("G1", 30)
        .classGroup("G2", 30);
  }

  private static ProblemBuilder split() {
    return base()
        .subgroup("G1-fr", 15, "G1", "language")
        .subgroup("G1-de", 15, "G1", "language")
        .subgroup("G1-labA", 15, "G1", "lab")
        .subgroup("G2-fr", 15, "G2", "language");
  }

  private static VerificationReport verify(ProblemBuilder builder, Assignment... assignments) {
    return TimetableVerifier.verify(builder.build(), new Timetable(List.of(assignments)));
  }

  private static void assertViolations(VerificationReport report, HardViolation... expected) {
    assertThat(report.violations()).containsExactly(expected);
    assertThat(report.isFeasible()).isEqualTo(expected.length == 0);
  }

  private static SessionId id(String lesson, int index) {
    return new SessionId(lesson, index);
  }

  private static HardViolation violation(
      HardConstraint constraint, List<String> resources, SessionId... sessions) {
    return new HardViolation(constraint, Arrays.asList(sessions), resources, Optional.empty());
  }

  private static HardViolation violation(
      HardConstraint constraint,
      int day,
      int period,
      List<String> resources,
      SessionId... sessions) {
    return new HardViolation(
        constraint, Arrays.asList(sessions), resources, Optional.of(new Slot(day, period)));
  }

  @Test
  void namesTheConstraintsH1ToH13() {
    assertThat(HardConstraint.values())
        .extracting(HardConstraint::code)
        .containsExactly(
            "H1", "H2", "H3", "H4", "H5", "H6", "H7", "H8", "H9", "H10", "H11", "H12", "H13");
  }

  // H1, S5.3

  @Test
  void reportsATeacherClashPerOccupiedSlot() {
    var builder = base().lesson("L1", "T1", "G1", 2).lesson("L2", "T1", "G2", 2);

    assertViolations(
        verify(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 0)),
        violation(TEACHER_CLASH, 0, 0, List.of("T1"), id("L1", 0), id("L2", 0)),
        violation(TEACHER_CLASH, 0, 1, List.of("T1"), id("L1", 0), id("L2", 0)));
  }

  @Test
  void acceptsATeacherInAdjacentSlots() {
    var builder = base().lesson("L1", "T1", "G1", 2).lesson("L2", "T1", "G2", 1);

    assertViolations(verify(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 2)));
  }

  // H2, S5.3

  @Test
  void reportsOneClassGroupClashListingEverySession() {
    var builder =
        split()
            .lesson("L1", "T1", "G1", 1)
            .lesson("L2", "T2", "G1-fr", 1)
            .lesson("L3", "T3", "G1-labA", 1);

    assertViolations(
        verify(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 0), at("L3", 0, 0, 0)),
        violation(STUDENT_CLASH, 0, 0, List.of("G1"), id("L1", 0), id("L2", 0), id("L3", 0)));
  }

  @Test
  void reportsAClashBetweenSubgroupsOfDifferentDivisions() {
    var builder = split().lesson("L1", "T1", "G1-fr", 1).lesson("L2", "T2", "G1-labA", 1);

    assertViolations(
        verify(builder, at("L1", 0, 1, 1), at("L2", 0, 1, 1)),
        violation(STUDENT_CLASH, 1, 1, List.of("G1-fr", "G1-labA"), id("L1", 0), id("L2", 0)));
  }

  @Test
  void reportsAClashOfOneSubgroupWithItself() {
    var builder = split().lesson("L1", "T1", "G1-fr", 1).lesson("L2", "T2", "G1-fr", 1);

    assertViolations(
        verify(builder, at("L1", 0, 1, 1), at("L2", 0, 1, 1)),
        violation(STUDENT_CLASH, 1, 1, List.of("G1-fr"), id("L1", 0), id("L2", 0)));
  }

  @Test
  void reportsASubgroupTaughtTwiceAndItsOverlapWithAnotherDivision() {
    var builder =
        split()
            .lesson("L1", "T1", "G1-fr", 1)
            .lesson("L2", "T2", "G1-fr", 1)
            .lesson("L3", "T3", "G1-labA", 1);

    assertViolations(
        verify(builder, at("L1", 0, 1, 1), at("L2", 0, 1, 1), at("L3", 0, 1, 1)),
        violation(STUDENT_CLASH, 1, 1, List.of("G1-fr"), id("L1", 0), id("L2", 0)),
        violation(
            STUDENT_CLASH,
            1,
            1,
            List.of("G1-fr", "G1-labA"),
            id("L1", 0),
            id("L2", 0),
            id("L3", 0)));
  }

  @Test
  void acceptsNonOverlappingStudentSetsAtTheSameSlot() {
    var builder =
        split()
            .lesson("L1", "T1", "G1-fr", 1)
            .lesson("L2", "T2", "G1-de", 1)
            .lesson("L3", "T3", "G2-fr", 1);

    assertViolations(verify(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 0), at("L3", 0, 0, 0)));
  }

  // H3, S5.3

  @Test
  void reportsARoomClash() {
    var builder = labLessons();

    assertViolations(
        verify(builder, at("L1", 0, 0, 0, "R1"), at("L2", 0, 0, 0, "R1")),
        violation(ROOM_CLASH, 0, 0, List.of("R1"), id("L1", 0), id("L2", 0)));
  }

  @Test
  void acceptsDifferentRoomsAtTheSameSlot() {
    assertViolations(verify(labLessons(), at("L1", 0, 0, 0, "R1"), at("L2", 0, 0, 0, "R2")));
  }

  private static ProblemBuilder labLessons() {
    return base()
        .room("R1", 30, "lab")
        .room("R2", 30, "lab")
        .lesson("L1", List.of("T1"), List.of("G1"), List.of(1), "lab")
        .lesson("L2", List.of("T2"), List.of("G2"), List.of(1), "lab");
  }

  // H4, S5.1

  @Test
  void reportsAMissingAssignment() {
    var builder = base().lesson("L1", "T1", "G1", 1);

    assertViolations(verify(builder), violation(SESSION_ASSIGNMENT, List.of(), id("L1", 0)));
  }

  @Test
  void reportsADuplicateOnceAndUsesTheFirstAssignmentElsewhere() {
    var builder = base().lesson("L1", "T1", "G1", 1).lesson("L2", "T1", "G2", 1);

    assertViolations(
        verify(builder, at("L1", 0, 0, 0), at("L1", 0, 1, 0), at("L1", 0, 2, 0), at("L2", 0, 0, 0)),
        violation(TEACHER_CLASH, 0, 0, List.of("T1"), id("L1", 0), id("L2", 0)),
        violation(SESSION_ASSIGNMENT, List.of(), id("L1", 0)));
  }

  @Test
  void reportsEveryAssignmentOfAnUnknownSession() {
    var builder = base().lesson("L1", "T1", "G1", 1);

    assertViolations(
        verify(builder, at("L1", 0, 0, 0), at("L9", 0, 0, 0), at("L1", 1, 0, 1)),
        violation(SESSION_ASSIGNMENT, 0, 0, List.of(), id("L9", 0)),
        violation(SESSION_ASSIGNMENT, 0, 1, List.of(), id("L1", 1)));
  }

  // H5, S5.4

  @Test
  void reportsEachOccupiedUnavailableSlot() {
    var builder = unavailableTeacher();

    assertViolations(
        verify(builder, at("L1", 0, 0, 0)),
        violation(TEACHER_UNAVAILABLE, 0, 1, List.of("T9"), id("L1", 0)));
  }

  @Test
  void acceptsASessionNextToAnUnavailableSlot() {
    assertViolations(verify(unavailableTeacher(), at("L1", 0, 0, 3)));
  }

  private static ProblemBuilder unavailableTeacher() {
    return base()
        .teacher(new Teacher("T9", "T9", Set.of(new Slot(0, 1)), Set.of()))
        .lesson("L1", "T9", "G1", 2);
  }

  // H6, S5.5

  @Test
  void reportsARoomSmallerThanTheSumOfTheStudentSets() {
    var builder =
        base()
            .room("R1", 59, "lab")
            .lesson("L1", List.of("T1"), List.of("G1", "G2"), List.of(1), "lab");

    assertViolations(
        verify(builder, at("L1", 0, 0, 0, "R1")),
        violation(ROOM_CAPACITY, 0, 0, List.of("R1"), id("L1", 0)));
  }

  @Test
  void acceptsARoomExactlyAsLargeAsTheStudentSets() {
    var builder =
        base()
            .room("R1", 60, "lab")
            .lesson("L1", List.of("T1"), List.of("G1", "G2"), List.of(1), "lab");

    assertViolations(verify(builder, at("L1", 0, 0, 0, "R1")));
  }

  // H7, S5.5

  @Test
  void reportsAMissingUnknownOrWrongTypeRoom() {
    var builder =
        base()
            .room("R1", 30, "gym")
            .lesson("L1", List.of("T1"), List.of("G1"), List.of(1, 1, 1), "lab");

    assertViolations(
        verify(builder, at("L1", 0, 0, 0), at("L1", 1, 1, 0, "R9"), at("L1", 2, 2, 0, "R1")),
        violation(ROOM_TYPE, 0, 0, List.of(), id("L1", 0)),
        violation(ROOM_TYPE, 1, 0, List.of("R9"), id("L1", 1)),
        violation(ROOM_TYPE, 2, 0, List.of("R1"), id("L1", 2)));
  }

  @Test
  void checksTheCapacityOfARoomOfAnotherType() {
    var builder =
        base().room("R1", 29, "gym").lesson("L1", List.of("T1"), List.of("G1"), List.of(1), "lab");

    assertViolations(
        verify(builder, at("L1", 0, 0, 0, "R1")),
        violation(ROOM_CAPACITY, 0, 0, List.of("R1"), id("L1", 0)),
        violation(ROOM_TYPE, 0, 0, List.of("R1"), id("L1", 0)));
  }

  @Test
  void aRoomOfAnotherTypeIsStillOccupied() {
    var builder =
        base()
            .room("R1", 30, "gym")
            .lesson("L1", List.of("T1"), List.of("G1"), List.of(1), "lab")
            .lesson("L2", List.of("T2"), List.of("G2"), List.of(1), "lab");

    assertViolations(
        verify(builder, at("L1", 0, 0, 0, "R1"), at("L2", 0, 0, 0, "R1")),
        violation(ROOM_CLASH, 0, 0, List.of("R1"), id("L1", 0), id("L2", 0)),
        violation(ROOM_TYPE, 0, 0, List.of("R1"), id("L1", 0)),
        violation(ROOM_TYPE, 0, 0, List.of("R1"), id("L2", 0)));
  }

  @Test
  void reportsARoomOnALessonWithoutRoomTypeAndNothingElseAboutThatRoom() {
    var builder =
        base().room("R1", 1, "lab").lesson("L1", "T1", "G1", 1).lesson("L2", "T2", "G2", 1);

    assertViolations(
        verify(builder, at("L1", 0, 0, 0, "R1"), at("L2", 0, 0, 0, "R1")),
        violation(ROOM_TYPE, 0, 0, List.of("R1"), id("L1", 0)),
        violation(ROOM_TYPE, 0, 0, List.of("R1"), id("L2", 0)));
  }

  // H8, S5.6

  @Test
  void reportsAPinnedSessionMovedToAnotherStart() {
    var builder = base().lesson("L1", "T1", "G1", 1).pin("L1", 0, 0, 0);

    assertViolations(
        verify(builder, at("L1", 0, 0, 1)), violation(PIN, 0, 0, List.of(), id("L1", 0)));
  }

  @Test
  void reportsAPinnedSessionMovedToAnotherRoom() {
    assertViolations(
        verify(pinnedRoom(), at("L1", 0, 0, 0, "R2")),
        violation(PIN, 0, 0, List.of("R1"), id("L1", 0)));
  }

  @Test
  void reportsThePinnedRoomWhenOnlyTheStartMoved() {
    assertViolations(
        verify(pinnedRoom(), at("L1", 0, 0, 1, "R1")),
        violation(PIN, 0, 0, List.of("R1"), id("L1", 0)));
  }

  @Test
  void acceptsAPinThatIsKept() {
    assertViolations(verify(pinnedRoom(), at("L1", 0, 0, 0, "R1")));
  }

  @Test
  void acceptsAnyRoomWhenThePinHasNone() {
    var builder =
        base()
            .room("R1", 30, "lab")
            .lesson("L1", List.of("T1"), List.of("G1"), List.of(1), "lab")
            .pin("L1", 0, 0, 0);

    assertViolations(verify(builder, at("L1", 0, 0, 0, "R1")));
  }

  @Test
  void reportsOnlyH4ForAnUnassignedPinnedSession() {
    var builder = base().lesson("L1", "T1", "G1", 1).pin("L1", 0, 0, 0);

    assertViolations(verify(builder), violation(SESSION_ASSIGNMENT, List.of(), id("L1", 0)));
  }

  private static ProblemBuilder pinnedRoom() {
    return base()
        .room("R1", 30, "lab")
        .room("R2", 30, "lab")
        .lesson("L1", List.of("T1"), List.of("G1"), List.of(1), "lab")
        .pin("L1", 0, 0, 0, "R1");
  }

  // H9, S5.7

  private static ProblemBuilder blocked() {
    return split()
        .lesson("L1", "T1", "G1-fr", 2, 1)
        .lesson("L2", "T2", "G1-de", 1, 2)
        .block("B1", "L1", "L2");
  }

  @Test
  void reportsABlockWhoseLessonsStartApart() {
    assertViolations(
        verify(
            blocked(), at("L1", 0, 0, 0), at("L1", 1, 1, 0), at("L2", 0, 2, 0), at("L2", 1, 0, 0)),
        violation(
            BLOCK_SIMULTANEITY, List.of("B1"), id("L1", 0), id("L1", 1), id("L2", 0), id("L2", 1)));
  }

  @Test
  void reportsABlockWhoseStartsMatchButLengthsDoNot() {
    assertViolations(
        verify(
            blocked(), at("L1", 0, 0, 0), at("L1", 1, 1, 0), at("L2", 0, 0, 0), at("L2", 1, 1, 0)),
        violation(
            BLOCK_SIMULTANEITY, List.of("B1"), id("L1", 0), id("L1", 1), id("L2", 0), id("L2", 1)));
  }

  @Test
  void acceptsABlockWithTheSameStartsInAnotherSessionOrder() {
    assertViolations(
        verify(
            blocked(), at("L1", 0, 0, 0), at("L1", 1, 1, 0), at("L2", 0, 1, 0), at("L2", 1, 0, 0)));
  }

  @Test
  void skipsABlockWithAnUnassignedSession() {
    assertViolations(
        verify(blocked(), at("L1", 0, 0, 0), at("L1", 1, 1, 0), at("L2", 0, 2, 0)),
        violation(SESSION_ASSIGNMENT, List.of(), id("L2", 1)));
  }

  @Test
  void skipsABlockWithADuplicateOrUnfitSession() {
    assertViolations(
        verify(
            blocked(),
            at("L1", 0, 0, 0),
            at("L1", 1, 1, 0),
            at("L2", 0, 2, 0),
            at("L2", 1, 3, 0),
            at("L2", 1, 3, 0)),
        violation(SESSION_ASSIGNMENT, List.of(), id("L2", 1)));
    assertViolations(
        verify(
            blocked(), at("L1", 0, 0, 2), at("L1", 1, 1, 0), at("L2", 0, 2, 0), at("L2", 1, 3, 0)),
        violation(SESSION_FIT, 0, 2, List.of(), id("L1", 0)));
  }

  // H10, S5.2

  @Test
  void reportsADoublePeriodAcrossABreakOrPastTheDay() {
    var builder = base().lesson("L1", "T1", "G1", 2, 2);

    assertViolations(
        verify(builder, at("L1", 0, 0, 2), at("L1", 1, 1, 5)),
        violation(SESSION_FIT, 0, 2, List.of(), id("L1", 0)),
        violation(SESSION_FIT, 1, 5, List.of(), id("L1", 1)));
  }

  @Test
  void reportsAStartOutsideTheGrid() {
    var builder = base().lesson("L1", "T1", "G1", 1);

    assertViolations(
        verify(builder, at("L1", 0, 5, 0)), violation(SESSION_FIT, 5, 0, List.of(), id("L1", 0)));
  }

  @Test
  void acceptsDoublePeriodsOnEitherSideOfABreak() {
    var builder = base().lesson("L1", "T1", "G1", 2, 2);

    assertViolations(verify(builder, at("L1", 0, 0, 1), at("L1", 1, 0, 3)));
  }

  @Test
  void leavesAnUnfitAssignmentOutOfClashesAndAvailability() {
    var builder =
        base()
            .teacher(new Teacher("T9", "T9", Set.of(new Slot(0, 2)), Set.of()))
            .room("R1", 30, "lab")
            .lesson("L1", List.of("T9"), List.of("G1"), List.of(2), "lab")
            .lesson("L2", List.of("T9"), List.of("G1"), List.of(1), "lab");

    assertViolations(
        verify(builder, at("L1", 0, 0, 2, "R1"), at("L2", 0, 0, 2, "R1")),
        violation(TEACHER_UNAVAILABLE, 0, 2, List.of("T9"), id("L2", 0)),
        violation(SESSION_FIT, 0, 2, List.of(), id("L1", 0)));
  }

  // S5.8

  @Test
  void reportsTheSameWhateverTheInputOrder() {
    var forward = base().lesson("L1", "T1", "G1", 1, 1).lesson("L2", "T1", "G1", 1, 1);
    var backward =
        problem()
            .classGroup("G2", 30)
            .classGroup("G1", 30)
            .teacher("T3")
            .teacher("T2")
            .teacher("T1")
            .lesson("L2", "T1", "G1", 1, 1)
            .lesson("L1", "T1", "G1", 1, 1);
    Assignment[] assignments = {
      at("L1", 0, 0, 0), at("L1", 1, 1, 0), at("L2", 0, 1, 0), at("L2", 1, 0, 0)
    };
    Assignment[] reversed = {assignments[3], assignments[2], assignments[1], assignments[0]};

    VerificationReport report = verify(forward, assignments);

    assertThat(report.violations()).hasSize(4);
    assertThat(verify(backward, reversed)).isEqualTo(report);
  }

  // Several Room types per Lesson: one Room per role

  private static ProblemBuilder twoRoles(String... types) {
    return base()
        .room("gym1", 30, "gym")
        .room("gym2", 30, "gym")
        .room("court", 30, "court")
        .room("small", 10, "court")
        .lesson("L", List.of("T1"), List.of("G1"), List.of(1), List.of(types));
  }

  @Test
  void acceptsOneRoomPerRole() {
    assertViolations(verify(twoRoles("gym", "court"), atRooms("L", 0, 0, 0, "gym1", "court")));
    assertViolations(verify(twoRoles("gym", "gym"), atRooms("L", 0, 0, 0, "gym1", "gym2")));
  }

  @Test
  void reportsARoleWithoutItsRoom() {
    assertViolations(
        verify(twoRoles("gym", "court"), atRooms("L", 0, 0, 0, "gym1")),
        violation(ROOM_TYPE, 0, 0, List.of(), id("L", 0)));
  }

  @Test
  void reportsAWrongTypeAndATooSmallRoomOfTheSecondRole() {
    assertViolations(
        verify(twoRoles("gym", "court"), atRooms("L", 0, 0, 0, "gym1", "gym2")),
        violation(ROOM_TYPE, 0, 0, List.of("gym2"), id("L", 0)));
    assertViolations(
        verify(twoRoles("gym", "court"), atRooms("L", 0, 0, 0, "gym1", "small")),
        violation(ROOM_CAPACITY, 0, 0, List.of("small"), id("L", 0)));
  }

  @Test
  void reportsOneRoomCoveringTwoRolesOfASession() {
    assertViolations(
        verify(twoRoles("gym", "gym"), atRooms("L", 0, 0, 0, "gym1", "gym1")),
        violation(ROOM_CLASH, 0, 0, List.of("gym1"), id("L", 0)));
  }

  @Test
  void reportsASecondRoleRoomHeldByAnotherSession() {
    ProblemBuilder builder =
        twoRoles("gym", "court").lesson("M", List.of("T2"), List.of("G2"), List.of(1), "court");

    assertViolations(
        verify(builder, atRooms("L", 0, 0, 0, "gym1", "court"), at("M", 0, 0, 0, "court")),
        violation(ROOM_CLASH, 0, 0, List.of("court"), id("L", 0), id("M", 0)));
  }

  @Test
  void reportsAPinnedRoomOfTheSecondRole() {
    ProblemBuilder builder = twoRoles("gym", "gym").pinRooms("L", 0, 0, 0, null, "gym2");

    assertViolations(verify(builder, atRooms("L", 0, 0, 0, "gym1", "gym2")));
    assertViolations(
        verify(builder, atRooms("L", 0, 0, 0, "gym2", "gym1")),
        violation(PIN, 0, 0, List.of("gym2"), id("L", 0)));
  }
}
