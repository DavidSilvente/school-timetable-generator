package com.schooltimetable.engine.verifier;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.atRooms;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static com.schooltimetable.engine.verifier.EntityKind.CLASS_GROUP;
import static com.schooltimetable.engine.verifier.EntityKind.LESSON;
import static com.schooltimetable.engine.verifier.EntityKind.SESSION;
import static com.schooltimetable.engine.verifier.EntityKind.TEACHER;
import static com.schooltimetable.engine.verifier.SoftConstraint.CHANGES;
import static com.schooltimetable.engine.verifier.SoftConstraint.GAPS;
import static com.schooltimetable.engine.verifier.SoftConstraint.SPREAD;
import static com.schooltimetable.engine.verifier.SoftConstraint.UNDESIRED_SLOTS;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.model.UndesiredSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SoftScoreTest {

  private static ProblemBuilder base() {
    return problem()
        .teacher("T1")
        .teacher("T2")
        .teacher("T3")
        .classGroup("G1", 30)
        .classGroup("G2", 30)
        .classGroup("G3", 30);
  }

  private static SoftScore score(ProblemBuilder builder, Assignment... assignments) {
    return TimetableVerifier.verify(builder.build(), new Timetable(List.of(assignments)))
        .softScore();
  }

  private static void assertPenalties(SoftScore score, SoftPenalty... expected) {
    assertThat(score.penalties()).containsExactly(expected);
    long sum = 0;
    for (SoftPenalty penalty : expected) {
      sum += penalty.cost();
    }
    assertThat(score.total()).isEqualTo(sum);
  }

  private static SoftPenalty penalty(
      SoftConstraint constraint, EntityKind kind, String id, int day, int count, long cost) {
    return new SoftPenalty(constraint, kind, id, Optional.of(day), count, cost);
  }

  private static SoftPenalty change(String session, long cost) {
    return new SoftPenalty(CHANGES, SESSION, session, Optional.empty(), 1, cost);
  }

  @Test
  void namesTheConstraintsS1ToS6() {
    assertThat(SoftConstraint.values())
        .extracting(SoftConstraint::code)
        .containsExactly("S1", "S2", "S3", "S4", "S5", "S6");
  }

  // S1

  @Test
  void countsTeacherGapsPerDayBySpan() {
    var builder =
        base().lesson("L1", "T1", "G1", 1, 1).lesson("L2", "T1", "G2", 2, 1).weights(3, 0, 0, 0);

    // Day 0: periods {0, 3, 4}; day 1: periods {0, 2}.
    assertPenalties(
        score(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 3), at("L1", 1, 1, 0), at("L2", 1, 1, 2)),
        penalty(GAPS, TEACHER, "T1", 0, 2, 6),
        penalty(GAPS, TEACHER, "T1", 1, 1, 3));
  }

  @Test
  void countsClassGroupGapsThroughOverlappingStudentSets() {
    var builder =
        base()
            .subgroup("G1-fr", 15, "G1", "language")
            .subgroup("G1-de", 15, "G1", "language")
            .lesson("L1", "T1", "G1", 1)
            .lesson("L2", "T2", "G1-fr", 1)
            .lesson("L3", "T3", "G1-de", 1, 1)
            .weights(5, 0, 0, 0);

    // G1 is busy in periods {0, 2, 5}; the parallel Subgroups count once.
    assertPenalties(
        score(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 2), at("L3", 0, 0, 2), at("L3", 1, 0, 5)),
        penalty(GAPS, TEACHER, "T3", 0, 2, 10),
        penalty(GAPS, CLASS_GROUP, "G1", 0, 3, 15));
  }

  @Test
  void costsNoGapForAContiguousDay() {
    var builder =
        base().lesson("L1", "T1", "G1", 2).lesson("L2", "T1", "G1", 1).weights(3, 0, 0, 0);

    assertPenalties(score(builder, at("L1", 0, 0, 0), at("L2", 0, 0, 2)));
  }

  // S2

  @Test
  void countsSessionsOfALessonBeyondTheFirstOfEachDay() {
    var builder = base().lesson("L1", "T1", "G1", 2, 1, 1, 1).weights(0, 4, 0, 0);

    assertPenalties(
        score(builder, at("L1", 0, 0, 0), at("L1", 1, 0, 2), at("L1", 2, 0, 3), at("L1", 3, 1, 0)),
        penalty(SPREAD, LESSON, "L1", 0, 2, 8));
  }

  // S3

  @Test
  void countsOccupiedUndesiredPeriodsPerTeacherAndDay() {
    var builder =
        base()
            .teacher(
                new Teacher(
                    "T9", "T9", Set.of(), Set.of(new Slot(0, 0), new Slot(0, 1), new Slot(1, 0))))
            .lesson("L1", "T9", "G1", 2, 1)
            .weights(0, 0, 7, 0);

    assertPenalties(
        score(builder, at("L1", 0, 0, 0), at("L1", 1, 1, 1)),
        penalty(UNDESIRED_SLOTS, TEACHER, "T9", 0, 2, 14));
  }

  @Test
  void keepsTheCostAsALong() {
    var builder =
        base()
            .teacher(new Teacher("T9", "T9", Set.of(), Set.of(new Slot(0, 0), new Slot(0, 1))))
            .lesson("L1", "T9", "G1", 2)
            .weights(0, 0, Integer.MAX_VALUE, 0);

    assertPenalties(
        score(builder, at("L1", 0, 0, 0)),
        penalty(UNDESIRED_SLOTS, TEACHER, "T9", 0, 2, 2L * Integer.MAX_VALUE));
  }

  private static StudentGroup classGroup(String id, UndesiredSet... sets) {
    return new StudentGroup(id, id, 30, Optional.empty(), Optional.empty(), List.of(sets));
  }

  @Test
  void countsAnUndesiredPeriodOfAClassGroupOnceAcrossItsSubgroups() {
    var builder =
        problem()
            .teacher("T1")
            .teacher("T2")
            .teacher("T3")
            .studentSet(
                classGroup(
                    "G1",
                    new UndesiredSet(
                        Set.of(new Slot(0, 0), new Slot(0, 1), new Slot(0, 2), new Slot(1, 0)),
                        100)))
            .subgroup("G1-fr", 15, "G1", "language")
            .subgroup("G1-de", 15, "G1", "language")
            .subgroup("G1-lab", 15, "G1", "lab")
            .lesson("FR", "T1", "G1-fr", 1)
            .lesson("DE", "T2", "G1-de", 1)
            .lesson("LAB", "T3", "G1-lab", 2);

    // Period 0 holds both language Subgroups; the lab Double covers periods 1 and 2.
    SoftScore score = score(builder, at("FR", 0, 0, 0), at("DE", 0, 0, 0), at("LAB", 0, 0, 1));

    assertPenalties(score, penalty(UNDESIRED_SLOTS, CLASS_GROUP, "G1", 0, 3, 300));
    assertThat(score.sessionsOf(score.penalties().getFirst()))
        .extracting(Object::toString)
        .containsExactly("DE#0", "FR#0", "LAB#0");
  }

  @Test
  void weighsEachUndesiredSetOfATeacherAndAClassGroup() {
    Set<Slot> first = Set.of(new Slot(0, 0));
    Set<Slot> both = Set.of(new Slot(0, 0), new Slot(0, 1));
    var builder =
        problem()
            .teacher(
                new Teacher(
                    "T1",
                    "T1",
                    Set.of(),
                    first,
                    List.of(new UndesiredSet(both, 5), new UndesiredSet(first, 11))))
            .studentSet(classGroup("G1", new UndesiredSet(first, 100), new UndesiredSet(both, 1)))
            .lesson("L1", "T1", "G1", 2)
            .weights(0, 0, 3, 0);

    SoftScore score = score(builder, at("L1", 0, 0, 0));

    assertPenalties(
        score,
        penalty(UNDESIRED_SLOTS, TEACHER, "T1", 0, 2, 3 + 2 * 5 + 11),
        penalty(UNDESIRED_SLOTS, CLASS_GROUP, "G1", 0, 2, 100 + 2));
    assertThat(score.total(UNDESIRED_SLOTS)).isEqualTo(126);
  }

  @Test
  void keepsTheScoreOfTeacherUndesiredSlotsWeighedByTheGlobalWeight() {
    var builder =
        base()
            .teacher(new Teacher("T8", "T8", Set.of(), Set.of(new Slot(0, 0), new Slot(1, 0))))
            .teacher(new Teacher("T9", "T9", Set.of(), Set.of(new Slot(0, 0))))
            .lesson("L1", List.of("T8", "T9"), List.of("G1"), List.of(1, 1))
            .weights(0, 0, 3, 0);

    assertPenalties(
        score(builder, at("L1", 0, 0, 0), at("L1", 1, 1, 0)),
        penalty(UNDESIRED_SLOTS, TEACHER, "T8", 0, 1, 3),
        penalty(UNDESIRED_SLOTS, TEACHER, "T8", 1, 1, 3),
        penalty(UNDESIRED_SLOTS, TEACHER, "T9", 0, 1, 3));
  }

  // S4

  private static ProblemBuilder labLesson(Integer... lengths) {
    return base()
        .room("R1", 30, "lab")
        .room("R2", 30, "lab")
        .lesson("L1", List.of("T1"), List.of("G1"), List.of(lengths), "lab");
  }

  @Test
  void costsOnePerSessionWhoseStartOrRoomChanged() {
    var builder =
        labLesson(1, 1, 1, 1)
            .reference(
                at("L1", 0, 0, 0, "R1"),
                at("L1", 1, 1, 0, "R1"),
                at("L1", 2, 2, 0, "R1"),
                at("L1", 3, 3, 0, "R1"))
            .weights(0, 0, 0, 9);

    assertPenalties(
        score(
            builder,
            at("L1", 0, 0, 0, "R1"),
            at("L1", 1, 1, 1, "R1"),
            at("L1", 2, 2, 0, "R2"),
            at("L1", 3, 3, 1, "R2")),
        change("L1#1", 9),
        change("L1#2", 9),
        change("L1#3", 9));
  }

  @Test
  void ignoresRoomsWhenTheReferenceHasNoneOrTheLessonNeedsNone() {
    var builder =
        labLesson(1)
            .lesson("L2", "T2", "G2", 1)
            .reference(at("L1", 0, 0, 0), at("L2", 0, 0, 0, "R1"))
            .weights(0, 0, 0, 9);

    assertPenalties(score(builder, at("L1", 0, 0, 0, "R1"), at("L2", 0, 0, 0)));
  }

  @Test
  void costsNothingForSessionsAbsentFromTheReferenceOrUnassigned() {
    var builder =
        base()
            .lesson("L1", "T1", "G1", 1, 1)
            .reference(at("L1", 1, 0, 0), at("L9", 0, 0, 0))
            .weights(0, 0, 0, 9);

    assertPenalties(score(builder, at("L1", 0, 1, 0)));
  }

  @Test
  void costsNothingWithoutAReference() {
    var builder = base().lesson("L1", "T1", "G1", 1).weights(0, 0, 0, 9);

    assertPenalties(score(builder, at("L1", 0, 1, 0)));
  }

  // S5.2

  @Test
  void leavesAnUnfitAssignmentOutOfTheSoftScore() {
    var builder =
        base()
            .teacher(new Teacher("T9", "T9", Set.of(), Set.of(new Slot(0, 5))))
            .lesson("L1", "T9", "G1", 1, 2)
            .reference(at("L1", 1, 0, 0))
            .weights(1, 1, 1, 1);

    assertPenalties(score(builder, at("L1", 0, 0, 0), at("L1", 1, 0, 5)));
  }

  // Weights, totals and order

  private static ProblemBuilder everyPenalty(int gaps, int spread, int undesired, int changes) {
    return problem()
        .teacher(new Teacher("T1", "T1", Set.of(), Set.of(new Slot(0, 0))))
        .classGroup("G1", 30)
        .lesson("L1", "T1", "G1", 1, 1)
        .reference(at("L1", 0, 1, 0))
        .weights(gaps, spread, undesired, changes);
  }

  @Test
  void emitsNoPenaltyForAWeightOfZero() {
    SoftScore score = score(everyPenalty(0, 0, 0, 0), at("L1", 0, 0, 0), at("L1", 1, 0, 2));

    assertPenalties(score);
    for (SoftConstraint constraint : SoftConstraint.values()) {
      assertThat(score.total(constraint)).isZero();
    }
  }

  @Test
  void sumsTheBreakdownInADeterministicOrder() {
    SoftScore score = score(everyPenalty(2, 3, 5, 7), at("L1", 0, 0, 0), at("L1", 1, 0, 2));

    assertPenalties(
        score,
        penalty(GAPS, TEACHER, "T1", 0, 1, 2),
        penalty(GAPS, CLASS_GROUP, "G1", 0, 1, 2),
        penalty(SPREAD, LESSON, "L1", 0, 1, 3),
        penalty(UNDESIRED_SLOTS, TEACHER, "T1", 0, 1, 5),
        change("L1#0", 7));
    assertThat(score.total()).isEqualTo(19);
    assertThat(score.total(GAPS)).isEqualTo(4);
    assertThat(score.total(SPREAD)).isEqualTo(3);
    assertThat(score.total(UNDESIRED_SLOTS)).isEqualTo(5);
    assertThat(score.total(CHANGES)).isEqualTo(7);
    assertThat(score(everyPenalty(2, 3, 5, 7), at("L1", 1, 0, 2), at("L1", 0, 0, 0)))
        .isEqualTo(score);
  }

  @Test
  void aSessionWithAnyChangedRoleRoomCountsOnce() {
    ProblemBuilder builder =
        problem()
            .teacher("T")
            .classGroup("G", 20)
            .room("gym1", 30, "gym")
            .room("gym2", 30, "gym")
            .room("court1", 30, "court")
            .room("court2", 30, "court")
            .lesson("L", List.of("T"), List.of("G"), List.of(1), List.of("gym", "court"))
            .weights(0, 0, 0, 7)
            .reference(atRooms("L", 0, 0, 0, "gym1", "court1"));

    assertThat(changes(builder, atRooms("L", 0, 0, 0, "gym1", "court1"))).isZero();
    assertThat(changes(builder, atRooms("L", 0, 0, 0, "gym1", "court2"))).isEqualTo(7);
    assertThat(changes(builder, atRooms("L", 0, 0, 0, "gym2", "court2"))).isEqualTo(7);
    builder.reference(atRooms("L", 0, 0, 0, "gym1"));
    assertThat(changes(builder, atRooms("L", 0, 0, 0, "gym1", "court2"))).isZero();
  }

  private static long changes(ProblemBuilder builder, Assignment assignment) {
    return TimetableVerifier.verify(builder.build(), new Timetable(List.of(assignment)))
        .softScore()
        .total(SoftConstraint.CHANGES);
  }
}
