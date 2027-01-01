package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.atRooms;
import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.sat.CpSolver;
import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.instances.SyntheticInstances;
import com.schooltimetable.engine.instances.SyntheticInstances.Size;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.UndesiredSet;
import com.schooltimetable.engine.solver.Cancellation;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveProgress;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CpSatSolverTest {

  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(10));
  private static final SolveOptions REGENERATE = new SolveOptions(Duration.ofSeconds(10), true);

  // H1

  @Test
  void h1ATeacherTeachesOneSessionAtATime() {
    solved(twoGroupsOneTeacher(grid(1, 2)).build());
    infeasible(twoGroupsOneTeacher(grid(1, 1)).build());
  }

  @Test
  void h1DoublePeriodsMayNotOverlapPartially() {
    infeasible(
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

  @Test
  void h2AClassGroupAttendsOneSessionAtATime() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 1))
            .teacher("T")
            .teacher("U")
            .classGroup("G", 30)
            .lesson("L1", "T", "G", 1)
            .lesson("L2", "U", "G", 1);
    infeasible(builder.build());
  }

  @Test
  void h2SubgroupsOfOneDivisionMayShareASlot() {
    solved(twoSubgroups("language", "language"));
  }

  @Test
  void h2SubgroupsOfDifferentDivisionsMayNotShareASlot() {
    infeasible(twoSubgroups("language", "lab"));
  }

  @Test
  void h2ASubgroupClashesWithItsClassGroup() {
    infeasible(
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

  @Test
  void h3ARoomHoldsOneSessionAtATime() {
    infeasible(twoLabLessons().room("R1", 30, "lab").build());

    SolveResult result =
        solved(twoLabLessons().room("R1", 30, "lab").room("R2", 30, "lab").build());

    assertThat(assignments(result))
        .extracting(a -> a.roomId().orElseThrow())
        .containsExactlyInAnyOrder("R1", "R2");
  }

  // H4

  @Test
  void h4EverySessionIsAssignedExactlyOnce() {
    SolveResult result =
        solved(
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

  @Test
  void h5ASessionAvoidsUnavailableSlotsInEveryPeriod() {
    Teacher teacher = new Teacher("T", "T", Set.of(new Slot(0, 0)), Set.of());
    ProblemBuilder builder =
        problem().grid(grid(1, 3)).teacher(teacher).classGroup("G", 20).lesson("L", "T", "G", 2);

    SolveResult result = solved(builder.build());

    assertThat(assignments(result)).containsExactly(at("L", 0, 0, 1));
  }

  @Test
  void h5NoAvailableStartIsInfeasible() {
    Teacher teacher = new Teacher("T", "T", Set.of(new Slot(0, 0)), Set.of());
    infeasible(
        problem()
            .grid(grid(1, 1))
            .teacher(teacher)
            .classGroup("G", 20)
            .lesson("L", "T", "G", 1)
            .build());
  }

  // H6

  @Test
  void h6TheRoomFitsAllStudentsOfTheSession() {
    SolveResult result =
        solved(jointLabLesson().room("small", 39, "lab").room("big", 40, "lab").build());

    assertThat(assignments(result)).extracting(Assignment::roomId).containsExactly(room("big"));
    infeasible(jointLabLesson().room("small", 39, "lab").build());
  }

  // H7

  @Test
  void h7TheRoomHasTheRequiredType() {
    SolveResult result =
        solved(
            jointLabLesson()
                .room("gym", 50, "gym")
                .room("lab", 50, "lab")
                .lesson("plain", "T", "A", 1)
                .build());

    assertThat(assignments(result))
        .extracting(Assignment::roomId)
        .containsExactly(room("lab"), Optional.empty());
    infeasible(jointLabLesson().room("gym", 50, "gym").build());
  }

  // H8

  @Test
  void h8APinFixesStartAndRoom() {
    SolveResult result =
        solved(
            jointLabLesson()
                .room("R1", 50, "lab")
                .room("R2", 50, "lab")
                .pin("L", 0, 3, 4, "R2")
                .build());

    assertThat(assignments(result)).containsExactly(at("L", 0, 3, 4, "R2"));
  }

  @Test
  void h8TwoPinsOfOneTeacherOnOneSlotAreInfeasible() {
    infeasible(twoGroupsOneTeacher(grid(1, 2)).pin("L1", 0, 0, 1).pin("L2", 0, 0, 1).build());
  }

  @Test
  void h8AnImpossiblePinIsInfeasible() {
    infeasible(
        problem()
            .grid(grid(1, 2))
            .teacher("T")
            .classGroup("G", 20)
            .lesson("L", "T", "G", 2)
            .pin("L", 0, 0, 1)
            .build());
    infeasible(
        jointLabLesson()
            .room("lab", 50, "lab")
            .room("gym", 50, "gym")
            .pin("L", 0, 0, 0, "gym")
            .build());
  }

  // H9

  @Test
  void h9ABlockUsesTheSameStartsForEverySessionLength() {
    Teacher late = new Teacher("U", "U", slots(0, 0, 1, 2), Set.of());

    SolveResult result = solved(block(grid(2, 4), Teacher.of("T"), late).build());

    List<Assignment> assignments = assignments(result);
    assertThat(assignments.subList(0, 2))
        .extracting(Assignment::start)
        .containsExactlyElementsOf(
            assignments.subList(2, 4).stream().map(Assignment::start).toList());
  }

  @Test
  void h9ABlockWhoseTeachersShareNoStartIsInfeasible() {
    Teacher early = new Teacher("T", "T", slots(0, 1), Set.of());
    Teacher late = new Teacher("U", "U", slots(0, 0), Set.of());
    infeasible(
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

  @Test
  void h10ADoublePeriodDoesNotCrossABreakOrTheDayEnd() {
    SolveResult result = solved(oneDouble(grid(1, 3, 1)));

    assertThat(assignments(result)).containsExactly(at("L", 0, 0, 1));
    infeasible(oneDouble(grid(2, 2, 1)));
  }

  // S1

  @Test
  void s1TeacherGapsAreAvoided() {
    SolveResult result =
        optimal(twoGroupsOneTeacher(grid(1, 3)).pin("L1", 0, 0, 0).weights(5, 0, 0, 0).build(), 0);

    assertThat(assignments(result)).contains(at("L2", 0, 0, 1));
  }

  @Test
  void s1UnavoidableTeacherGapsAreCounted() {
    optimal(
        twoGroupsOneTeacher(grid(1, 4))
            .pin("L1", 0, 0, 0)
            .pin("L2", 0, 0, 3)
            .weights(5, 0, 0, 0)
            .build(),
        10);
  }

  @Test
  void s1ClassGroupGapsCountSubgroupSessionsOnce() {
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

    SolveResult result = optimal(builder.build(), 0);

    assertThat(assignments(result)).contains(at("MA", 0, 0, 1));
    optimal(builder.pin("MA", 0, 0, 2).build(), 3);
  }

  // S2

  @Test
  void s2SessionsOfALessonSpreadOverDays() {
    SolveResult result = optimal(spread(grid(2, 3)), 0);

    assertThat(assignments(result))
        .extracting(a -> a.start().day())
        .containsExactlyInAnyOrder(0, 1);
    optimal(spread(grid(1, 3)), 7);
  }

  // S3

  @Test
  void s3UndesiredSlotsAreAvoidedOrCounted() {
    Teacher teacher = new Teacher("T", "T", Set.of(), slots(0, 0, 1));
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 4))
            .teacher(teacher)
            .classGroup("G", 20)
            .lesson("L", "T", "G", 2)
            .weights(0, 0, 4, 0);

    SolveResult result = optimal(builder.build(), 0);

    assertThat(assignments(result)).containsExactly(at("L", 0, 0, 2));
    optimal(builder.pin("L", 0, 0, 0).build(), 8);
  }

  @Test
  void s3UndesiredSetsOfAClassGroupCostOncePerOccupiedPeriod() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 3))
            .teacher("T")
            .teacher("U")
            .studentSet(
                new StudentGroup(
                    "G",
                    "G",
                    30,
                    Optional.empty(),
                    Optional.empty(),
                    List.of(
                        new UndesiredSet(slots(0, 0, 1), 100), new UndesiredSet(slots(0, 0), 7))))
            .subgroup("G-fr", 15, "G", "language")
            .subgroup("G-de", 15, "G", "language")
            .lesson("FR", "T", "G-fr", 1)
            .lesson("DE", "U", "G-de", 1)
            .block("B", "FR", "DE");

    SolveResult result = optimal(builder.build(), 0);

    assertThat(assignments(result)).containsExactlyInAnyOrder(at("FR", 0, 0, 2), at("DE", 0, 0, 2));
    optimal(builder.pin("FR", 0, 0, 0).build(), 107);
  }

  @Test
  void s3UndesiredSetsOfATeacherAddToTheGlobalOnes() {
    Teacher teacher =
        new Teacher(
            "T",
            "T",
            Set.of(),
            slots(0, 0),
            List.of(new UndesiredSet(slots(0, 0, 1), 5), new UndesiredSet(slots(0, 2), 50)));
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 3))
            .teacher(teacher)
            .classGroup("G", 20)
            .lesson("L", "T", "G", 1)
            .weights(0, 0, 4, 0);

    SolveResult result = optimal(builder.build(), 5);

    assertThat(assignments(result)).containsExactly(at("L", 0, 0, 1));
    optimal(builder.pin("L", 0, 0, 0).build(), 9);
  }

  // H13 and the spread rules of S2

  @Test
  void h11AHardSpreadRuleBoundsTheStartsOfEveryDaySet() {
    ProblemBuilder builder =
        problem()
            .grid(grid(3, 2))
            .teacher("T")
            .classGroup("G", 20)
            .lesson("L", "T", "G", 1, 1)
            .hardSpread("r", List.of("L"), limit(0, 0, 0), limit(1, 1, 1), limit(1, 1, 2));

    SolveResult result = optimal(builder.build(), 0);

    assertThat(assignments(result))
        .extracting(a -> a.start().day())
        .containsExactlyInAnyOrder(1, 2);
    infeasible(builder.pin("L", 0, 0, 0).build());
  }

  @Test
  void s2ASoftSpreadRuleCostsItsExcessAndShortfall() {
    ProblemBuilder builder =
        problem()
            .grid(grid(3, 2))
            .teacher("T")
            .teacher("U")
            .classGroup("G", 20)
            .classGroup("H", 20)
            .lesson("L", "T", "G", 2)
            .lesson("M", "U", "H", 1)
            .softSpread("r", 7, List.of("L", "M"), limit(0, 1, 0), limit(1, 2, 1), limit(2, 2, 2));

    optimal(builder.build(), 7);
    // Both on day 0: 1 over there, 1 short on day 1 and 2 short on day 2.
    optimal(builder.pin("L", 0, 0, 0).pin("M", 0, 0, 0).build(), 28);
  }

  // S4

  @Test
  void s4TheReferenceStartAndRoomAreKept() {
    SolveResult result =
        optimal(
            jointLabLesson()
                .room("R1", 50, "lab")
                .room("R2", 50, "lab")
                .reference(at("L", 0, 2, 3, "R2"), at("removed", 0, 0, 0))
                .weights(0, 0, 0, 6)
                .build(),
            0);

    assertThat(assignments(result)).containsExactly(at("L", 0, 2, 3, "R2"));
  }

  @Test
  void s4AChangedRoomOrStartCostsOnce() {
    ProblemBuilder builder =
        jointLabLesson()
            .room("R1", 50, "lab")
            .room("R2", 50, "lab")
            .reference(at("L", 0, 2, 3, "R2"))
            .weights(0, 0, 0, 6);

    optimal(builder.pin("L", 0, 0, 0, "R1").build(), 6);
  }

  @Test
  void s4AnImpossibleReferenceStartOrRoomCostsOne() {
    optimal(referencedLesson(at("L", 0, 9, 9)), 6);
    optimal(referencedLesson(at("L", 0, 0, 0, "gone")), 0);
    optimal(
        jointLabLesson()
            .room("R1", 50, "lab")
            .reference(at("L", 0, 0, 0, "gone"))
            .weights(0, 0, 0, 6)
            .build(),
        6);
  }

  @Test
  void s4SessionsAbsentFromTheReferenceCostNothing() {
    SolveResult result =
        optimal(
            twoGroupsOneTeacher(grid(1, 2))
                .reference(at("L1", 0, 0, 1))
                .weights(0, 0, 0, 6)
                .build(),
            0);

    assertThat(assignments(result)).containsExactly(at("L1", 0, 0, 1), at("L2", 0, 0, 0));
  }

  // Minimal changes first

  @Test
  void withAnUnchangedProblemRegenerationChangesNoSession() {
    Assignment first = at("L1", 0, 0, 0, "R2");
    Assignment second = at("L2", 0, 0, 3, "R1");
    Problem problem =
        problem()
            .grid(grid(1, 4))
            .teacher("T")
            .classGroup("A", 20)
            .classGroup("B", 20)
            .room("R1", 30, "lab")
            .room("R2", 30, "lab")
            .lesson("L1", List.of("T"), List.of("A"), List.of(1), "lab")
            .lesson("L2", List.of("T"), List.of("B"), List.of(1), "lab")
            .reference(first, second)
            .weights(5, 0, 0, 0)
            .build();
    assertThat(TimetableVerifier.verify(problem, problem.reference().orElseThrow()).violations())
        .isEmpty();

    SolveResult regenerated = solved(problem, REGENERATE);

    assertThat(assignments(regenerated)).containsExactly(first, second);
    assertThat(regenerated.status()).isEqualTo(SolveStatus.OPTIMAL);
    assertThat(regenerated.objective()).hasValue(10);
    assertThat(assignments(optimal(problem, 0))).isNotEqualTo(List.of(first, second));
  }

  @Test
  void pinnedSessionsNeverMove() {
    ProblemBuilder builder =
        problem()
            .grid(grid(1, 6))
            .teacher("T")
            .classGroup("A", 20)
            .classGroup("B", 20)
            .classGroup("C", 20)
            .lesson("L1", "T", "A", 1)
            .lesson("L2", "T", "B", 1)
            .lesson("L3", "T", "C", 1)
            .reference(at("L1", 0, 0, 0), at("L2", 0, 0, 2), at("L3", 0, 0, 5))
            .pin("L1", 0, 0, 2)
            .weights(5, 0, 0, 1);

    SolveResult regenerated = solved(builder.build(), REGENERATE);

    // L1 moves to its Pin and displaces L2; L3 stays, although moving it too would close the gap.
    assertThat(assignments(regenerated)).contains(at("L1", 0, 0, 2), at("L3", 0, 0, 5));
    assertThat(assignments(regenerated)).doesNotContain(at("L2", 0, 0, 2));
    assertThat(regenerated.status()).isEqualTo(SolveStatus.OPTIMAL);
    assertThat(regenerated.objective()).hasValue(5 + 2);
    optimal(builder.build(), 3);
  }

  @Test
  void withoutAReferenceMinimizingChangesFirstHasNoEffect() {
    Problem problem =
        twoGroupsOneTeacher(grid(1, 4))
            .pin("L1", 0, 0, 0)
            .pin("L2", 0, 0, 3)
            .weights(5, 0, 0, 1)
            .build();
    SolveResult plain = optimal(problem, 10);

    SolveResult regenerated = solved(problem, REGENERATE);

    assertThat(regenerated.status()).isEqualTo(plain.status());
    assertThat(regenerated.objective()).isEqualTo(plain.objective());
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

  // Warm start (docs/spike-report.md, criterion 2)

  @Test
  void withoutAReferenceItStartsFromTheGreedyTimetableAndIsNeverWorse() {
    Problem problem = SyntheticInstances.generate(Size.MEDIUM, 1).problem();
    SolveOptions shortLimit = new SolveOptions(Duration.ofSeconds(2));
    long greedy = new GreedySolver().solve(problem, OPTIONS).objective().orElseThrow();

    SolveResult result = new CpSatSolver().solve(problem, shortLimit);

    assertThat(result.status()).isIn(SolveStatus.OPTIMAL, SolveStatus.FEASIBLE);
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
    assertThat(result.objective().orElseThrow()).isLessThanOrEqualTo(greedy);
  }

  // Stopping after presolve, unlike a short time limit, does not depend on the machine's load.
  @Test
  void whenCpSatFindsNothingItReturnsTheGreedyTimetable() {
    Problem problem = SyntheticInstances.generate(Size.REFERENCE, 1).problem();
    SolveResult greedy = new GreedySolver().solve(problem, OPTIONS);
    CpSatSolver findsNothing =
        new CpSatSolver(() -> {
          CpSolver solver = new CpSolver();
          solver.getParameters().setStopAfterPresolve(true);
          return solver;
        });

    SolveResult result = findsNothing.solve(problem, OPTIONS);

    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertThat(result.timetable()).isEqualTo(greedy.timetable());
    assertThat(result.objective()).isEqualTo(greedy.objective());
  }

  /** The limit is so long that what this test itself takes cannot reach a quarter of it. */
  @Test
  void theGreedyWarmStartGetsAQuarterOfTheTimeLimitAndCpSatWhatRemains() {
    Duration limit = Duration.ofHours(1);
    Duration taken = Duration.ofMillis(50);
    List<Duration> shares = new ArrayList<>();
    Solver warmStarter =
        (problem, options, listener, cancellation) -> {
          shares.add(options.timeLimit());
          try {
            Thread.sleep(taken);
          } catch (InterruptedException e) {
            throw new AssertionError(e);
          }
          return SolveResult.without(SolveStatus.UNKNOWN, taken);
        };
    List<CpSolver> runs = new ArrayList<>();
    CpSatSolver solver =
        new CpSatSolver(
            () -> {
              CpSolver run = new CpSolver();
              runs.add(run);
              return run;
            },
            warmStarter);

    solver.solve(
        problem().teacher("T").classGroup("A", 20).lesson("L", "T", "A", 1).build(),
        new SolveOptions(limit));

    assertThat(shares).containsExactly(limit.dividedBy(4));
    // What the warm start took is gone, and nothing else of its share.
    assertThat(runs.getFirst().getParameters().getMaxTimeInSeconds())
        .isGreaterThan(limit.minus(limit.dividedBy(4)).toMillis() / 1e3)
        .isLessThanOrEqualTo(limit.minus(taken).toMillis() / 1e3);
  }

  // FR-1 AC2

  @Test
  void itEndsWithinItsTimeLimitWithTheBestTimetableItReported() {
    Problem problem = SyntheticInstances.generate(Size.REFERENCE, 1).problem();
    Duration limit = Duration.ofSeconds(3);
    CpSatSolver solver = new CpSatSolver(); // loads the native library before the clock starts
    List<SolveProgress> progress = new ArrayList<>();

    long started = System.nanoTime();
    SolveResult result =
        solver.solve(problem, new SolveOptions(limit), progress::add, new Cancellation());
    Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

    // The tolerance covers CP-SAT noticing that its time is up and reading back its solution.
    assertThat(elapsed).isLessThanOrEqualTo(limit.plusMillis(500));
    assertThat(result.elapsed()).isLessThanOrEqualTo(elapsed);
    assertThat(result.status()).isIn(SolveStatus.OPTIMAL, SolveStatus.FEASIBLE);
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
    assertThat(result.objective()).hasValue(progress.getLast().objective());
  }

  // assertions

  private static List<Assignment> assignments(SolveResult result) {
    return result.timetable().orElseThrow().assignments();
  }

  private static SolveResult solved(Problem problem) {
    return solved(problem, OPTIONS);
  }

  private static SolveResult solved(Problem problem, SolveOptions options) {
    SolveResult result = new CpSatSolver().solve(problem, options);
    assertThat(result.status()).isIn(SolveStatus.OPTIMAL, SolveStatus.FEASIBLE);
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
    return result;
  }

  private static SolveResult optimal(Problem problem, long score) {
    SolveResult result = solved(problem);
    assertThat(result.status()).isEqualTo(SolveStatus.OPTIMAL);
    assertThat(result.objective()).hasValue(score);
    return result;
  }

  private static void infeasible(Problem problem) {
    SolveResult result = new CpSatSolver().solve(problem, OPTIONS);
    assertThat(result.status()).isEqualTo(SolveStatus.INFEASIBLE);
  }

  // Several Room types per Lesson

  private static ProblemBuilder gymAndCourt(int periods, List<String> types) {
    return problem()
        .grid(grid(1, periods))
        .teacher("T")
        .teacher("U")
        .classGroup("G", 20)
        .classGroup("H", 20)
        .room("court", 30, "court")
        .room("gym1", 30, "gym")
        .lesson("L", List.of("T"), List.of("G"), List.of(1), types);
  }

  @Test
  void assignsOneRoomPerRole() {
    SolveResult result = solved(gymAndCourt(1, List.of("gym", "court")).build());

    assertThat(assignments(result).getFirst().roomIds()).containsExactly("gym1", "court");
  }

  @Test
  void oneRoomDoesNotCoverTwoRolesOfASession() {
    infeasible(gymAndCourt(1, List.of("gym", "gym")).build());
    solved(gymAndCourt(1, List.of("gym", "gym")).room("gym2", 30, "gym").build());
  }

  @Test
  void theRoomOfASecondRoleIsNotSharedWithAnotherSession() {
    ProblemBuilder builder =
        gymAndCourt(1, List.of("gym", "court"))
            .lesson("M", List.of("U"), List.of("H"), List.of(1), "court");

    infeasible(builder.build());
  }

  @Test
  void keepsThePinnedRoomOfTheSecondRole() {
    SolveResult result =
        solved(
            gymAndCourt(1, List.of("gym", "gym"))
                .room("gym2", 30, "gym")
                .pinRooms("L", 0, 0, 0, null, "gym1")
                .build());

    assertThat(assignments(result).getFirst().roomIds()).containsExactly("gym2", "gym1");
  }

  @Test
  void keepsTheReferenceRoomsOfEveryRole() {
    SolveResult result =
        solved(
            gymAndCourt(2, List.of("gym", "gym"))
                .room("gym2", 30, "gym")
                .room("gym3", 30, "gym")
                .weights(0, 0, 0, 5)
                .reference(atRooms("L", 0, 0, 1, "gym3", "gym2"))
                .build());

    assertThat(result.objective()).hasValue(0);
    assertThat(assignments(result).getFirst().roomIds()).containsExactly("gym3", "gym2");
  }
}
