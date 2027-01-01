package com.schooltimetable.engine.model;

import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.InvalidProblemException.Code;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class InvalidProblemExceptionTest {

  private record Case(Code code, Supplier<?> invalid, Map<String, Object> params, String message) {
    @Override
    public String toString() {
      return code.name();
    }
  }

  private static ProblemBuilder base() {
    return problem().teacher("T1").classGroup("G1", 30).classGroup("G2", 30);
  }

  private static ProblemBuilder twoLessons() {
    return base().lesson("L1", "T1", "G1", 1).lesson("L2", "T1", "G2", 1);
  }

  private static ProblemBuilder pinnable() {
    return base().room("R1", 30, "lab").lesson("L1", "T1", "G1", 1);
  }

  private static Case rejects(
      Code code, ProblemBuilder builder, Map<String, Object> params, String message) {
    return new Case(code, builder::build, params, message);
  }

  private static Map<String, Object> entity(String kind, String id) {
    return Map.of("kind", kind, "id", id);
  }

  private static Map<String, Object> entity(String kind, String id, String key, Object value) {
    return Map.of("kind", kind, "id", id, key, value);
  }

  private static Map<String, Object> pin(String lessonId, int index) {
    return Map.of("kind", "Pin", "lessonId", lessonId, "index", index);
  }

  private static Map<String, Object> pin(String lessonId, int index, String key, Object value) {
    return Map.of("kind", "Pin", "lessonId", lessonId, "index", index, key, value);
  }

  private static Stream<Case> cases() {
    return Stream.of(
        rejects(
            Code.TIME_GRID_NO_DAYS,
            problem().grid(new TimeGrid(List.of(), List.of(new Period("P1", false)))),
            Map.of(),
            "Time grid: days are empty"),
        rejects(
            Code.TIME_GRID_NO_PERIODS,
            problem().grid(new TimeGrid(List.of("Mon"), List.of())),
            Map.of(),
            "Time grid: periods are empty"),
        rejects(
            Code.DUPLICATE_ID,
            base().teacher("T1"),
            entity("Teacher", "T1"),
            "Teacher T1: duplicate id"),
        rejects(
            Code.TEACHER_SLOT_OUTSIDE_GRID,
            base().teacher(new Teacher("T9", "T9", Set.of(new Slot(5, 0)), Set.of())),
            Map.of("kind", "Teacher", "id", "T9", "day", 5, "period", 0),
            "Teacher T9: slot (5,0) is outside the grid"),
        rejects(
            Code.STUDENT_SET_SIZE_NOT_POSITIVE,
            base().classGroup("G9", 0),
            entity("Student set", "G9"),
            "Student set G9: size must be positive"),
        rejects(
            Code.STUDENT_SET_UNKNOWN_PARENT,
            base().subgroup("S9", 10, "G9", "language"),
            entity("Student set", "S9", "parentId", "G9"),
            "Student set S9: unknown parent G9"),
        rejects(
            Code.STUDENT_SET_PARENT_IS_SUBGROUP,
            base().subgroup("S1", 10, "G1", "language").subgroup("S9", 5, "S1", "lab"),
            entity("Student set", "S9", "parentId", "S1"),
            "Student set S9: parent S1 is a Subgroup"),
        rejects(
            Code.STUDENT_SET_BLANK_DIVISION,
            base().subgroup("S9", 10, "G1", " "),
            entity("Student set", "S9"),
            "Student set S9: blank Division"),
        rejects(
            Code.STUDENT_SET_LARGER_THAN_PARENT,
            base().subgroup("S9", 31, "G1", "language"),
            entity("Student set", "S9", "parentId", "G1"),
            "Student set S9: larger than its Class group G1"),
        rejects(
            Code.ROOM_CAPACITY_NOT_POSITIVE,
            base().room("R9", 0, "lab"),
            entity("Room", "R9"),
            "Room R9: capacity must be positive"),
        rejects(
            Code.ROOM_BLANK_TYPE,
            base().room("R9", 30, " "),
            entity("Room", "R9"),
            "Room R9: blank type"),
        rejects(
            Code.LESSON_UNKNOWN_SUBJECT,
            base()
                .withoutAutoSubjects()
                .lesson(
                    new Lesson(
                        "L1", "MAT", List.of("T1"), List.of("G1"), List.of(1), Optional.empty())),
            entity("Lesson", "L1", "subjectId", "MAT"),
            "Lesson L1: unknown subject MAT"),
        rejects(
            Code.LESSON_NO_TEACHER,
            base().lesson("L1", List.of(), List.of("G1"), List.of(1)),
            entity("Lesson", "L1"),
            "Lesson L1: no teacher"),
        rejects(
            Code.LESSON_UNKNOWN_TEACHER,
            base().lesson("L1", "T9", "G1", 1),
            entity("Lesson", "L1", "teacherId", "T9"),
            "Lesson L1: unknown teacher T9"),
        rejects(
            Code.LESSON_REPEATED_TEACHER,
            base().lesson("L1", List.of("T1", "T1"), List.of("G1"), List.of(1)),
            entity("Lesson", "L1", "teacherId", "T1"),
            "Lesson L1: repeated teacher T1"),
        rejects(
            Code.LESSON_NO_STUDENT_SET,
            base().lesson("L1", List.of("T1"), List.of(), List.of(1)),
            entity("Lesson", "L1"),
            "Lesson L1: no student set"),
        rejects(
            Code.LESSON_UNKNOWN_STUDENT_SET,
            base().lesson("L1", "T1", "G9", 1),
            entity("Lesson", "L1", "studentSetId", "G9"),
            "Lesson L1: unknown student set G9"),
        rejects(
            Code.LESSON_OVERLAPPING_STUDENT_SETS,
            base()
                .subgroup("S1", 10, "G1", "language")
                .lesson("L1", List.of("T1"), List.of("G1", "S1"), List.of(1)),
            Map.of("kind", "Lesson", "id", "L1", "studentSetId", "G1", "otherStudentSetId", "S1"),
            "Lesson L1: student sets G1 and S1 overlap"),
        rejects(
            Code.LESSON_NO_SESSION,
            base().lesson("L1", "T1", "G1"),
            entity("Lesson", "L1"),
            "Lesson L1: no session"),
        rejects(
            Code.LESSON_INVALID_SESSION_LENGTH,
            base().lesson("L1", "T1", "G1", 3),
            entity("Lesson", "L1", "length", 3),
            "Lesson L1: session length 3 is not 1 or 2"),
        rejects(
            Code.LESSON_BLANK_ROOM_TYPE,
            base().lesson("L1", List.of("T1"), List.of("G1"), List.of(1), " "),
            entity("Lesson", "L1"),
            "Lesson L1: blank room type"),
        rejects(
            Code.BLOCK_TOO_FEW_LESSONS,
            twoLessons().block("B1", "L1"),
            entity("Block", "B1"),
            "Block B1: fewer than 2 lessons"),
        rejects(
            Code.BLOCK_UNKNOWN_LESSON,
            twoLessons().block("B1", "L1", "L9"),
            entity("Block", "B1", "lessonId", "L9"),
            "Block B1: unknown lesson L9"),
        rejects(
            Code.BLOCK_LESSON_IN_ANOTHER_BLOCK,
            twoLessons().block("B1", "L1", "L2").block("B2", "L2", "L1"),
            entity("Block", "B2", "lessonId", "L2"),
            "Block B2: lesson L2 is already in a block"),
        rejects(
            Code.BLOCK_SESSION_LENGTHS_DIFFER,
            twoLessons().lesson("L3", "T1", "G1", 1, 1).block("B1", "L1", "L3"),
            entity("Block", "B1", "lessonId", "L3"),
            "Block B1: session lengths of lesson L3 differ"),
        rejects(
            Code.PIN_UNKNOWN_SESSION,
            pinnable().pin("L1", 1, 0, 0),
            pin("L1", 1),
            "Pin of session L1#1: unknown session"),
        rejects(
            Code.PIN_DUPLICATE,
            pinnable().pin("L1", 0, 0, 0).pin("L1", 0, 1, 0),
            pin("L1", 0),
            "Pin of session L1#0: two pins"),
        rejects(
            Code.PIN_START_OUTSIDE_GRID,
            pinnable().pin("L1", 0, 0, 6),
            Map.of("kind", "Pin", "lessonId", "L1", "index", 0, "day", 0, "period", 6),
            "Pin of session L1#0: start (0,6) is outside the grid"),
        rejects(
            Code.PIN_UNKNOWN_ROOM,
            pinnable().pin("L1", 0, 0, 0, "R9"),
            pin("L1", 0, "roomId", "R9"),
            "Pin of session L1#0: unknown room R9"),
        rejects(
            Code.PIN_ROOM_WITHOUT_ROOM_TYPE,
            pinnable().pin("L1", 0, 0, 0, "R1"),
            pin("L1", 0, "roomId", "R1"),
            "Pin of session L1#0: room R1 on a lesson without Room type"),
        rejects(
            Code.SPREAD_RULE_UNKNOWN_LESSON,
            twoLessons().hardSpread("r", List.of("L9"), limit(0, 1, 0)),
            entity("Spread rule", "r", "lessonId", "L9"),
            "Spread rule r: unknown lesson L9"),
        rejects(
            Code.SPREAD_RULE_REPEATED_LESSON,
            twoLessons().hardSpread("r", List.of("L1", "L1"), limit(0, 1, 0)),
            entity("Spread rule", "r", "lessonId", "L1"),
            "Spread rule r: repeated lesson L1"),
        rejects(
            Code.SPREAD_RULE_DAY_OUTSIDE_GRID,
            twoLessons().hardSpread("r", List.of("L1"), limit(0, 1, 5)),
            Map.of("kind", "Spread rule", "id", "r", "day", 5),
            "Spread rule r: day 5 is outside the grid"),
        new Case(
            Code.UNKNOWN_STUDENT_SET,
            () -> base().build().overlaps("G1", "G9"),
            Map.of("studentSetId", "G9"),
            "Unknown student set G9"),
        new Case(
            Code.SOFT_WEIGHTS_NEGATIVE,
            () -> new SoftWeights(-1, 2, 3, 4),
            Map.of("gaps", -1, "spread", 2, "undesiredSlots", 3, "changes", 4),
            "Soft weights must be non-negative: gaps=-1 spread=2 undesiredSlots=3 changes=4"));
  }

  @ParameterizedTest
  @MethodSource("cases")
  void carriesItsCodeAndParameters(Case rejected) {
    InvalidProblemException error =
        catchThrowableOfType(InvalidProblemException.class, () -> rejected.invalid().get());

    assertThat(error.code()).isEqualTo(rejected.code());
    assertThat(error.params()).isEqualTo(rejected.params());
    assertThat(error).hasMessage(rejected.message());
  }

  @Test
  void everyCodeHasACase() {
    assertThat(cases().map(Case::code))
        .containsExactlyInAnyOrderElementsOf(Arrays.asList(Code.values()));
  }
}
