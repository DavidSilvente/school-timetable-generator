package com.schooltimetable.engine.model;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.schooltimetable.engine.ProblemBuilder;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProblemTest {

  private static ProblemBuilder base() {
    return problem().teacher("T1").teacher("T2").classGroup("G1", 30).classGroup("G2", 30);
  }

  private static void assertRejected(ProblemBuilder builder, String id, String reason) {
    assertThatThrownBy(builder::build)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(id)
        .hasMessageContaining(reason);
  }

  private static Lesson lesson(String subjectId, List<String> teachers, List<String> sets) {
    return new Lesson("L1", subjectId, teachers, sets, List.of(1), Optional.empty());
  }

  @Test
  void buildsAValidProblem() {
    Problem problem =
        base()
            .subgroup("G1-fr", 30, "G1", "language")
            .room("R1", 30, "lab")
            .lesson("L1", "T1", "G1", 2, 1)
            .lesson("L2", List.of("T2"), List.of("G2"), List.of(1, 2), "lab")
            .block("B1", "L1", "L2")
            .pin("L2", 1, 4, 5, "R1")
            .weights(1, 2, 3, 4)
            .build();

    assertThat(problem.sessions())
        .extracting(s -> s.id().toString(), Session::length)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("L1#0", 2),
            org.assertj.core.groups.Tuple.tuple("L1#1", 1),
            org.assertj.core.groups.Tuple.tuple("L2#0", 1),
            org.assertj.core.groups.Tuple.tuple("L2#1", 2));
    assertThat(problem.teacher("T1")).map(Teacher::id).contains("T1");
    assertThat(problem.studentSet("G1-fr")).map(StudentGroup::id).contains("G1-fr");
    assertThat(problem.room("R1")).map(Room::id).contains("R1");
    assertThat(problem.lesson("L2")).map(Lesson::id).contains("L2");
    assertThat(problem.session(new SessionId("L1", 1))).map(Session::length).contains(1);
    assertThat(problem.blockOf("L2")).map(SimultaneousBlock::id).contains("B1");
    assertThat(problem.pinOf(new SessionId("L2", 1))).map(Pin::start).contains(new Slot(4, 5));
    assertThat(problem.teacher("T9")).isEmpty();
    assertThat(problem.session(new SessionId("L1", 2))).isEmpty();
    assertThat(problem.blockOf("L9")).isEmpty();
    assertThat(problem.pinOf(new SessionId("L1", 0))).isEmpty();
    assertThat(problem.timeGrid()).isEqualTo(ProblemBuilder.defaultGrid());
    assertThat(problem.teachers()).hasSize(2);
    assertThat(problem.studentSets()).hasSize(3);
    assertThat(problem.rooms()).hasSize(1);
    assertThat(problem.subjects()).hasSize(2);
    assertThat(problem.lessons()).hasSize(2);
    assertThat(problem.blocks()).hasSize(1);
    assertThat(problem.pins()).hasSize(1);
    assertThat(problem.weights()).isEqualTo(new SoftWeights(1, 2, 3, 4));
    assertThat(problem.reference()).isEmpty();
  }

  // S4.1

  @Test
  void rejectsEmptyDays() {
    assertRejected(
        problem().grid(new TimeGrid(List.of(), List.of(new Period("P1", false)))), "days", "empty");
  }

  @Test
  void rejectsEmptyPeriods() {
    assertRejected(problem().grid(new TimeGrid(List.of("Mon"), List.of())), "periods", "empty");
  }

  @Test
  void rejectsDuplicateTeacherId() {
    assertRejected(base().teacher("T1"), "T1", "duplicate");
  }

  @Test
  void rejectsDuplicateStudentSetId() {
    assertRejected(base().classGroup("G1", 10), "G1", "duplicate");
  }

  @Test
  void rejectsDuplicateRoomId() {
    assertRejected(base().room("R1", 30, "lab").room("R1", 20, "gym"), "R1", "duplicate");
  }

  @Test
  void rejectsDuplicateSubjectId() {
    assertRejected(base().subject("MAT").subject("MAT"), "MAT", "duplicate");
  }

  @Test
  void rejectsDuplicateLessonId() {
    assertRejected(
        base().lesson("L1", "T1", "G1", 1).lesson("L1", "T2", "G2", 1), "L1", "duplicate");
  }

  @Test
  void rejectsDuplicateBlockId() {
    ProblemBuilder builder =
        base()
            .lesson("L1", "T1", "G1", 1)
            .lesson("L2", "T2", "G2", 1)
            .lesson("L3", "T1", "G1", 1)
            .lesson("L4", "T2", "G2", 1)
            .block("B1", "L1", "L2")
            .block("B1", "L3", "L4");

    assertRejected(builder, "B1", "duplicate");
  }

  // S4.2

  @Test
  void rejectsUnavailableSlotOutsideTheGrid() {
    Teacher teacher = new Teacher("T9", "T9", Set.of(new Slot(5, 0)), Set.of());

    assertRejected(base().teacher(teacher), "T9", "outside the grid");
  }

  @Test
  void rejectsAnUndesiredSetItCannotScore() {
    UndesiredSet outside = new UndesiredSet(Set.of(new Slot(0, 6)), 1);
    Teacher teacher = new Teacher("T9", "T9", Set.of(), Set.of(), List.of(outside));
    StudentGroup group =
        new StudentGroup("G9", "G9", 10, Optional.empty(), Optional.empty(), List.of(outside));

    assertThatThrownBy(() -> ProblemBuilder.problem().teacher(teacher).build())
        .isInstanceOf(InvalidProblemException.class)
        .hasMessageContaining("Teacher T9");
    assertThatThrownBy(() -> ProblemBuilder.problem().studentSet(group).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Student set G9");
    assertThatThrownBy(() -> new UndesiredSet(Set.of(), 0))
        .hasMessageContaining("weight must be positive");
    assertThatThrownBy(() ->
            new StudentGroup(
                "S9", "S9", 10, Optional.of("G1"), Optional.of("lab"), List.of(outside)))
        .hasMessageContaining("Subgroup S9");
  }

  @Test
  void rejectsUndesiredSlotOutsideTheGrid() {
    Teacher teacher = new Teacher("T9", "T9", Set.of(), Set.of(new Slot(0, 6)));

    assertRejected(base().teacher(teacher), "T9", "outside the grid");
  }

  // S4.3

  @Test
  void rejectsStudentSetWithoutStudents() {
    assertRejected(base().classGroup("G9", 0), "G9", "size");
  }

  @Test
  void rejectsSubgroupWithUnknownParent() {
    assertRejected(base().subgroup("S9", 10, "G9", "language"), "S9", "unknown");
  }

  @Test
  void rejectsSubgroupOfASubgroup() {
    assertRejected(
        base().subgroup("S1", 10, "G1", "language").subgroup("S9", 5, "S1", "lab"),
        "S9",
        "is a Subgroup");
  }

  @Test
  void rejectsBlankDivision() {
    assertRejected(base().subgroup("S9", 10, "G1", " "), "S9", "Division");
  }

  @Test
  void rejectsSubgroupWithoutDivision() {
    StudentGroup subgroup = new StudentGroup("S9", "S9", 10, Optional.of("G1"), Optional.empty());

    assertRejected(base().studentSet(subgroup), "S9", "Division");
  }

  @Test
  void rejectsSubgroupLargerThanItsClassGroup() {
    assertRejected(base().subgroup("S9", 31, "G1", "language"), "S9", "larger");
  }

  // S4.4

  @Test
  void rejectsRoomWithoutCapacity() {
    assertRejected(base().room("R9", 0, "lab"), "R9", "capacity");
  }

  @Test
  void rejectsRoomWithBlankType() {
    assertRejected(base().room("R9", 30, " "), "R9", "type");
  }

  // S4.5

  @Test
  void rejectsUnknownSubject() {
    assertRejected(
        base().withoutAutoSubjects().lesson(lesson("X9", List.of("T1"), List.of("G1"))),
        "L1",
        "unknown subject X9");
  }

  @Test
  void rejectsLessonWithoutTeacher() {
    assertRejected(base().lesson("L1", List.of(), List.of("G1"), List.of(1)), "L1", "no teacher");
  }

  @Test
  void rejectsUnknownTeacher() {
    assertRejected(base().lesson("L1", "T9", "G1", 1), "L1", "unknown teacher T9");
  }

  @Test
  void rejectsRepeatedTeacher() {
    assertRejected(
        base().lesson("L1", List.of("T1", "T1"), List.of("G1"), List.of(1)),
        "L1",
        "repeated teacher T1");
  }

  @Test
  void rejectsLessonWithoutStudentSet() {
    assertRejected(
        base().lesson("L1", List.of("T1"), List.of(), List.of(1)), "L1", "no student set");
  }

  @Test
  void rejectsUnknownStudentSet() {
    assertRejected(base().lesson("L1", "T1", "G9", 1), "L1", "unknown student set G9");
  }

  @Test
  void rejectsOverlappingStudentSets() {
    assertRejected(
        base()
            .subgroup("S1", 10, "G1", "language")
            .lesson("L1", List.of("T1"), List.of("G1", "S1"), List.of(1)),
        "L1",
        "G1 and S1 overlap");
  }

  @Test
  void rejectsLessonWithoutSession() {
    assertRejected(base().lesson("L1", "T1", "G1"), "L1", "no session");
  }

  @Test
  void rejectsSessionLengthOtherThanOneOrTwo() {
    assertRejected(base().lesson("L1", "T1", "G1", 3), "L1", "length 3");
    assertRejected(base().lesson("L2", "T1", "G1", 0), "L2", "length 0");
  }

  @Test
  void rejectsLessonWithBlankRoomType() {
    assertRejected(
        base().lesson("L1", List.of("T1"), List.of("G1"), List.of(1), " "), "L1", "room type");
  }

  // S4.6

  private static ProblemBuilder twoLessons() {
    return base().lesson("L1", "T1", "G1", 2, 1).lesson("L2", "T2", "G2", 1, 2);
  }

  @Test
  void rejectsBlockWithFewerThanTwoLessons() {
    assertRejected(twoLessons().block("B1", "L1"), "B1", "fewer than 2");
  }

  @Test
  void rejectsBlockWithUnknownLesson() {
    assertRejected(twoLessons().block("B1", "L1", "L9"), "B1", "unknown lesson L9");
  }

  @Test
  void rejectsLessonInTwoBlocks() {
    assertRejected(twoLessons().block("B1", "L1", "L2").block("B2", "L2", "L1"), "B2", "lesson L2");
  }

  @Test
  void rejectsBlockWithDifferentSessionLengths() {
    assertRejected(
        twoLessons().lesson("L3", "T1", "G1", 1, 1).block("B1", "L1", "L3"),
        "B1",
        "session lengths");
  }

  // S4.7

  private static ProblemBuilder pinnable() {
    return base().room("R1", 30, "lab").lesson("L1", "T1", "G1", 1);
  }

  @Test
  void rejectsPinOnUnknownSession() {
    assertRejected(pinnable().pin("L1", 1, 0, 0), "L1#1", "unknown session");
    assertRejected(pinnable().pin("L9", 0, 0, 0), "L9#0", "unknown session");
  }

  @Test
  void rejectsTwoPinsOnOneSession() {
    assertRejected(pinnable().pin("L1", 0, 0, 0).pin("L1", 0, 1, 0), "L1#0", "two pins");
  }

  @Test
  void rejectsPinStartOutsideTheGrid() {
    assertRejected(pinnable().pin("L1", 0, 0, 6), "L1#0", "outside the grid");
  }

  @Test
  void rejectsPinWithUnknownRoom() {
    assertRejected(pinnable().pin("L1", 0, 0, 0, "R9"), "L1#0", "unknown room R9");
  }

  @Test
  void rejectsPinnedRoomOnLessonWithoutRoomType() {
    assertRejected(pinnable().pin("L1", 0, 0, 0, "R1"), "L1#0", "Room type");
  }

  // S4.8

  @Test
  void acceptsReferenceNamingAnUnknownSession() {
    Problem problem = pinnable().reference(at("L9", 0, 0, 0, "R9")).build();

    assertThat(problem.reference())
        .map(Timetable::assignments)
        .contains(List.of(at("L9", 0, 0, 0, "R9")));
  }

  // Overlap rule

  private static Problem splitProblem() {
    return base()
        .subgroup("fr", 15, "G1", "language")
        .subgroup("de", 15, "G1", "language")
        .subgroup("labA", 15, "G1", "lab")
        .subgroup("G2-labA", 15, "G2", "lab")
        .build();
  }

  private static void assertOverlap(String a, String b, boolean expected) {
    Problem problem = splitProblem();

    assertThat(problem.overlaps(a, b)).isEqualTo(expected);
    assertThat(problem.overlaps(b, a)).isEqualTo(expected);
  }

  @Test
  void aStudentSetOverlapsItself() {
    assertOverlap("G1", "G1", true);
    assertOverlap("fr", "fr", true);
  }

  @Test
  void aClassGroupOverlapsItsSubgroup() {
    assertOverlap("G1", "fr", true);
    assertOverlap("G2", "fr", false);
  }

  @Test
  void subgroupsOfOneDivisionDoNotOverlap() {
    assertOverlap("fr", "de", false);
  }

  @Test
  void subgroupsOfDifferentDivisionsOverlap() {
    assertOverlap("fr", "labA", true);
  }

  @Test
  void subgroupsOfDifferentClassGroupsDoNotOverlap() {
    assertOverlap("fr", "G2-labA", false);
    assertOverlap("G1", "G2", false);
  }

  @Test
  void rejectsABlankTypeAmongTheRoomTypesAndAPinBeyondTheRoles() {
    ProblemBuilder blank =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym", " "));
    ProblemBuilder beyond =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("G", 30, "gym")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym"))
            .pinRooms("L", 0, 0, 0, "G", "G");

    assertThatThrownBy(blank::build).hasMessageContaining("blank room type");
    assertThatThrownBy(beyond::build).hasMessageContaining("role 2");
  }
}
