package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver.Encoding;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class CpSatSolverTest {

  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(10));

  // H1

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h1ATeacherTeachesOneSessionAtATime(Encoding encoding) {
    solved(encoding, twoGroupsOneTeacher(grid(1, 2)).build());
    infeasible(encoding, twoGroupsOneTeacher(grid(1, 1)).build());
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h1DoublePeriodsMayNotOverlapPartially(Encoding encoding) {
    infeasible(
        encoding,
        problem()
            .grid(grid(1, 3))
            .teacher("T")
            .classGroup("A", 20)
            .classGroup("B", 20)
            .lesson("L1", "T", "A", 2)
            .lesson("L2", "T", "B", 2)
            .build());
  }

  // H2

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h2AClassGroupAttendsOneSessionAtATime(Encoding encoding) {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 1))
            .teacher("T")
            .teacher("U")
            .classGroup("G", 30)
            .lesson("L1", "T", "G", 1)
            .lesson("L2", "U", "G", 1);
    infeasible(encoding, builder.build());
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h2SubgroupsOfOneDivisionMayShareASlot(Encoding encoding) {
    solved(encoding, twoSubgroups("language", "language"));
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h2SubgroupsOfDifferentDivisionsMayNotShareASlot(Encoding encoding) {
    infeasible(encoding, twoSubgroups("language", "lab"));
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h2ASubgroupClashesWithItsClassGroup(Encoding encoding) {
    infeasible(
        encoding,
        problem()
            .grid(grid(1, 1))
            .teacher("T")
            .teacher("U")
            .classGroup("G", 30)
            .subgroup("G-fr", 15, "G", "language")
            .lesson("L1", "T", "G", 1)
            .lesson("L2", "U", "G-fr", 1)
            .build());
  }

  // H3

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h3ARoomHoldsOneSessionAtATime(Encoding encoding) {
    infeasible(encoding, twoLabLessons().room("R1", 30, "lab").build());

    SolveResult result =
        solved(encoding, twoLabLessons().room("R1", 30, "lab").room("R2", 30, "lab").build());

    assertThat(assignments(result))
        .extracting(a -> a.roomId().orElseThrow())
        .containsExactlyInAnyOrder("R1", "R2");
  }

  // H4

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h4EverySessionIsAssignedExactlyOnce(Encoding encoding) {
    SolveResult result =
        solved(
            encoding,
            problem()
                .teacher("T")
                .classGroup("G", 20)
                .room("R1", 30, "lab")
                .room("R2", 30, "lab")
                .lesson("L", List.of("T"), List.of("G"), List.of(2, 1, 1), "lab")
                .build());

    assertThat(assignments(result))
        .extracting(Assignment::session)
        .containsExactly(new SessionId("L", 0), new SessionId("L", 1), new SessionId("L", 2));
  }

  // H5

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h5ASessionAvoidsUnavailableSlotsInEveryPeriod(Encoding encoding) {
    Teacher teacher = new Teacher("T", "T", Set.of(new Slot(0, 0)), Set.of());
    ProblemBuilder builder =
        problem().grid(grid(1, 3)).teacher(teacher).classGroup("G", 20).lesson("L", "T", "G", 2);

    SolveResult result = solved(encoding, builder.build());

    assertThat(assignments(result)).containsExactly(at("L", 0, 0, 1));
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h5NoAvailableStartIsInfeasible(Encoding encoding) {
    Teacher teacher = new Teacher("T", "T", Set.of(new Slot(0, 0)), Set.of());
    infeasible(
        encoding,
        problem()
            .grid(grid(1, 1))
            .teacher(teacher)
            .classGroup("G", 20)
            .lesson("L", "T", "G", 1)
            .build());
  }

  // H6

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h6TheRoomFitsAllStudentsOfTheSession(Encoding encoding) {
    SolveResult result =
        solved(encoding, jointLabLesson().room("small", 39, "lab").room("big", 40, "lab").build());

    assertThat(assignments(result)).extracting(Assignment::roomId).containsExactly(room("big"));
    infeasible(encoding, jointLabLesson().room("small", 39, "lab").build());
  }

  // H7

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h7TheRoomHasTheRequiredType(Encoding encoding) {
    SolveResult result =
        solved(
            encoding,
            jointLabLesson()
                .room("gym", 50, "gym")
                .room("lab", 50, "lab")
                .lesson("plain", "T", "A", 1)
                .build());

    assertThat(assignments(result))
        .extracting(Assignment::roomId)
        .containsExactly(room("lab"), Optional.empty());
    infeasible(encoding, jointLabLesson().room("gym", 50, "gym").build());
  }

  // H8

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h8APinFixesStartAndRoom(Encoding encoding) {
    SolveResult result =
        solved(
            encoding,
            jointLabLesson()
                .room("R1", 50, "lab")
                .room("R2", 50, "lab")
                .pin("L", 0, 3, 4, "R2")
                .build());

    assertThat(assignments(result)).containsExactly(at("L", 0, 3, 4, "R2"));
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h8TwoPinsOfOneTeacherOnOneSlotAreInfeasible(Encoding encoding) {
    infeasible(
        encoding, twoGroupsOneTeacher(grid(1, 2)).pin("L1", 0, 0, 1).pin("L2", 0, 0, 1).build());
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h8AnImpossiblePinIsInfeasible(Encoding encoding) {
    infeasible(
        encoding,
        problem()
            .grid(grid(1, 2))
            .teacher("T")
            .classGroup("G", 20)
            .lesson("L", "T", "G", 2)
            .pin("L", 0, 0, 1)
            .build());
    infeasible(
        encoding,
        jointLabLesson()
            .room("lab", 50, "lab")
            .room("gym", 50, "gym")
            .pin("L", 0, 0, 0, "gym")
            .build());
  }

  // H9

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h9ABlockUsesTheSameStartsForEverySessionLength(Encoding encoding) {
    Teacher late = new Teacher("U", "U", slots(0, 0, 1, 2), Set.of());

    SolveResult result = solved(encoding, block(grid(2, 4), Teacher.of("T"), late).build());

    List<Assignment> assignments = assignments(result);
    assertThat(assignments.subList(0, 2))
        .extracting(Assignment::start)
        .containsExactlyElementsOf(
            assignments.subList(2, 4).stream().map(Assignment::start).toList());
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h9ABlockWhoseTeachersShareNoStartIsInfeasible(Encoding encoding) {
    Teacher early = new Teacher("T", "T", slots(0, 1), Set.of());
    Teacher late = new Teacher("U", "U", slots(0, 0), Set.of());
    infeasible(
        encoding,
        problem()
            .grid(grid(1, 2))
            .teacher(early)
            .teacher(late)
            .classGroup("G", 30)
            .subgroup("G-fr", 15, "G", "language")
            .subgroup("G-de", 15, "G", "language")
            .lesson("FR", "T", "G-fr", 1)
            .lesson("DE", "U", "G-de", 1)
            .block("B", "FR", "DE")
            .build());
  }

  // H10

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void h10ADoublePeriodDoesNotCrossABreakOrTheDayEnd(Encoding encoding) {
    SolveResult result = solved(encoding, oneDouble(grid(1, 3, 1)));

    assertThat(assignments(result)).containsExactly(at("L", 0, 0, 1));
    infeasible(encoding, oneDouble(grid(2, 2, 1)));
  }

  // S1

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s1TeacherGapsAreAvoided(Encoding encoding) {
    SolveResult result =
        optimal(
            encoding,
            twoGroupsOneTeacher(grid(1, 3)).pin("L1", 0, 0, 0).weights(5, 0, 0, 0).build(),
            0);

    assertThat(assignments(result)).contains(at("L2", 0, 0, 1));
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s1UnavoidableTeacherGapsAreCounted(Encoding encoding) {
    optimal(
        encoding,
        twoGroupsOneTeacher(grid(1, 4))
            .pin("L1", 0, 0, 0)
            .pin("L2", 0, 0, 3)
            .weights(5, 0, 0, 0)
            .build(),
        10);
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s1ClassGroupGapsCountSubgroupSessionsOnce(Encoding encoding) {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 3))
            .teacher("T")
            .teacher("U")
            .teacher("V")
            .classGroup("G", 30)
            .subgroup("G-fr", 15, "G", "language")
            .subgroup("G-de", 15, "G", "language")
            .lesson("FR", "T", "G-fr", 1)
            .lesson("DE", "U", "G-de", 1)
            .lesson("MA", "V", "G", 1)
            .pin("FR", 0, 0, 0)
            .pin("DE", 0, 0, 0)
            .weights(3, 0, 0, 0);

    SolveResult result = optimal(encoding, builder.build(), 0);

    assertThat(assignments(result)).contains(at("MA", 0, 0, 1));
    optimal(encoding, builder.pin("MA", 0, 0, 2).build(), 3);
  }

  // S2

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s2SessionsOfALessonSpreadOverDays(Encoding encoding) {
    SolveResult result = optimal(encoding, spread(grid(2, 3)), 0);

    assertThat(assignments(result))
        .extracting(a -> a.start().day())
        .containsExactlyInAnyOrder(0, 1);
    optimal(encoding, spread(grid(1, 3)), 7);
  }

  // S3

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s3UndesiredSlotsAreAvoidedOrCounted(Encoding encoding) {
    Teacher teacher = new Teacher("T", "T", Set.of(), slots(0, 0, 1));
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 4))
            .teacher(teacher)
            .classGroup("G", 20)
            .lesson("L", "T", "G", 2)
            .weights(0, 0, 4, 0);

    SolveResult result = optimal(encoding, builder.build(), 0);

    assertThat(assignments(result)).containsExactly(at("L", 0, 0, 2));
    optimal(encoding, builder.pin("L", 0, 0, 0).build(), 8);
  }

  // S4

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s4TheReferenceStartAndRoomAreKept(Encoding encoding) {
    SolveResult result =
        optimal(
            encoding,
            jointLabLesson()
                .room("R1", 50, "lab")
                .room("R2", 50, "lab")
                .reference(at("L", 0, 2, 3, "R2"), at("removed", 0, 0, 0))
                .weights(0, 0, 0, 6)
                .build(),
            0);

    assertThat(assignments(result)).containsExactly(at("L", 0, 2, 3, "R2"));
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s4AChangedRoomOrStartCostsOnce(Encoding encoding) {
    ProblemBuilder builder =
        jointLabLesson()
            .room("R1", 50, "lab")
            .room("R2", 50, "lab")
            .reference(at("L", 0, 2, 3, "R2"))
            .weights(0, 0, 0, 6);

    optimal(encoding, builder.pin("L", 0, 0, 0, "R1").build(), 6);
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s4AnImpossibleReferenceStartOrRoomCostsOne(Encoding encoding) {
    optimal(encoding, referencedLesson(at("L", 0, 9, 9)), 6);
    optimal(encoding, referencedLesson(at("L", 0, 0, 0, "gone")), 0);
    optimal(
        encoding,
        jointLabLesson()
            .room("R1", 50, "lab")
            .reference(at("L", 0, 0, 0, "gone"))
            .weights(0, 0, 0, 6)
            .build(),
        6);
  }

  @ParameterizedTest
  @EnumSource(Encoding.class)
  void s4SessionsAbsentFromTheReferenceCostNothing(Encoding encoding) {
    SolveResult result =
        optimal(
            encoding,
            twoGroupsOneTeacher(grid(1, 2))
                .reference(at("L1", 0, 0, 1))
                .weights(0, 0, 0, 6)
                .build(),
            0);

    assertThat(assignments(result)).containsExactly(at("L1", 0, 0, 1), at("L2", 0, 0, 0));
  }

  // fixtures

  private static ProblemBuilder twoGroupsOneTeacher(TimeGrid grid) {
    return problem()
        .grid(grid)
        .teacher("T")
        .classGroup("A", 20)
        .classGroup("B", 20)
        .lesson("L1", "T", "A", 1)
        .lesson("L2", "T", "B", 1);
  }

  private static Problem twoSubgroups(String first, String second) {
    return problem()
        .grid(grid(1, 1))
        .teacher("T")
        .teacher("U")
        .classGroup("G", 30)
        .subgroup("S1", 15, "G", first)
        .subgroup("S2", 15, "G", second)
        .lesson("L1", "T", "S1", 1)
        .lesson("L2", "U", "S2", 1)
        .build();
  }

  private static ProblemBuilder twoLabLessons() {
    return problem()
        .grid(grid(1, 3))
        .teacher("T")
        .teacher("U")
        .classGroup("A", 20)
        .classGroup("B", 20)
        .lesson("L1", List.of("T"), List.of("A"), List.of(2), "lab")
        .lesson("L2", List.of("U"), List.of("B"), List.of(2), "lab");
  }

  private static ProblemBuilder jointLabLesson() {
    return problem()
        .teacher("T")
        .classGroup("A", 20)
        .classGroup("B", 20)
        .lesson("L", List.of("T"), List.of("A", "B"), List.of(1), "lab");
  }

  private static ProblemBuilder block(TimeGrid grid, Teacher first, Teacher second) {
    return problem()
        .grid(grid)
        .teacher(first)
        .teacher(second)
        .classGroup("G", 30)
        .subgroup("G-fr", 15, "G", "language")
        .subgroup("G-de", 15, "G", "language")
        .lesson("FR", first.id(), "G-fr", 2, 1)
        .lesson("DE", second.id(), "G-de", 2, 1)
        .block("B", "FR", "DE");
  }

  private static Problem oneDouble(TimeGrid grid) {
    return problem().grid(grid).teacher("T").classGroup("G", 20).lesson("L", "T", "G", 2).build();
  }

  private static Problem spread(TimeGrid grid) {
    return problem()
        .grid(grid)
        .teacher("T")
        .classGroup("G", 20)
        .lesson("L", "T", "G", 1, 1)
        .weights(0, 7, 0, 0)
        .build();
  }

  private static Problem referencedLesson(Assignment reference) {
    return problem()
        .teacher("T")
        .classGroup("G", 20)
        .lesson("L", "T", "G", 1)
        .reference(reference)
        .weights(0, 0, 0, 6)
        .build();
  }

  private static TimeGrid grid(int days, int periods, int... breaksAfter) {
    return new TimeGrid(
        IntStream.range(0, days).mapToObj(d -> "D" + d).toList(),
        IntStream.rangeClosed(1, periods)
            .mapToObj(p -> new Period("P" + p, Arrays.stream(breaksAfter).anyMatch(b -> b == p)))
            .toList());
  }

  /** The Slots of Day {@code day} at the given Periods. */
  private static Set<Slot> slots(int day, int... periods) {
    return Set.copyOf(Arrays.stream(periods).mapToObj(p -> new Slot(day, p)).toList());
  }

  private static Optional<String> room(String id) {
    return Optional.of(id);
  }

  // assertions

  private static List<Assignment> assignments(SolveResult result) {
    return result.timetable().orElseThrow().assignments();
  }

  private static SolveResult solved(Encoding encoding, Problem problem) {
    SolveResult result = new CpSatSolver(encoding).solve(problem, OPTIONS);
    assertThat(result.status()).isIn(SolveStatus.OPTIMAL, SolveStatus.FEASIBLE);
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
    return result;
  }

  private static SolveResult optimal(Encoding encoding, Problem problem, long score) {
    SolveResult result = solved(encoding, problem);
    assertThat(result.status()).isEqualTo(SolveStatus.OPTIMAL);
    assertThat(result.objective()).hasValue(score);
    return result;
  }

  private static void infeasible(Encoding encoding, Problem problem) {
    SolveResult result = new CpSatSolver(encoding).solve(problem, OPTIONS);
    assertThat(result.status()).isEqualTo(SolveStatus.INFEASIBLE);
  }
}
