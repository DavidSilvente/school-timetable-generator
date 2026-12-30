package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.BLOCK;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.CLASS_GROUP_CLASHES;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.LESSON_LOAD;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.ROOM_CLASHES;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.ROOM_REQUIREMENT;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.SPREAD_RULE;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.TEACHER_AVAILABILITY;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.TEACHER_CLASHES;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.sat.CpSolverStatus;
import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.instances.InfeasibleInstances;
import com.schooltimetable.engine.instances.InfeasibleInstances.Infeasible;
import com.schooltimetable.engine.instances.SyntheticInstances;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind;
import com.schooltimetable.engine.solver.diagnosis.Diagnosis;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.LongFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CpSatDiagnoserTest {

  private static final Duration LIMIT = Duration.ofSeconds(10);
  private static final long SEED = 1;

  // H11 and H12

  @Test
  void aHardDailyMaximumIsNamedWithTheClashesAndTheLoads() {
    Problem problem =
        lessonsOfOneTeacher(TeacherLimit.hard(TeacherLimit.Kind.PERIODS_PER_DAY, 1), 6);

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrderElementsOf(
            withLoads(6, group(Kind.TEACHER_MAX_PERIODS, "T"), group(TEACHER_CLASHES, "T")));
  }

  @Test
  void aHardMaximumOfDaysIsNamedWithTheClashesAndTheLoads() {
    Problem problem = lessonsOfOneTeacher(TeacherLimit.hard(TeacherLimit.Kind.DAYS, 1), 7);

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrderElementsOf(
            withLoads(7, group(Kind.TEACHER_MAX_DAYS, "T"), group(TEACHER_CLASHES, "T")));
  }

  @Test
  void aSoftLimitIsNoCauseOfInfeasibility() {
    Problem problem = lessonsOfOneTeacher(TeacherLimit.soft(TeacherLimit.Kind.DAYS, 1, 100), 7);

    assertThat(new CpSatDiagnoser().diagnose(problem, new SolveOptions(LIMIT)).status())
        .isEqualTo(Diagnosis.Status.FEASIBLE);
  }

  /** One-Period Lessons of Teacher T, each to its own Class group, on the default grid. */
  private static Problem lessonsOfOneTeacher(TeacherLimit limit, int lessons) {
    ProblemBuilder builder =
        problem().teacher(new Teacher("T", "T", Set.of(), Set.of(), List.of(), List.of(limit)));
    for (int i = 0; i < lessons; i++) {
      builder.classGroup("G" + i, 30).lesson("L" + i, "T", "G" + i, 1);
    }
    return builder.build();
  }

  private static List<ConflictGroup> withLoads(int lessons, ConflictGroup... others) {
    List<ConflictGroup> expected = new ArrayList<>(List.of(others));
    for (int i = 0; i < lessons; i++) {
      expected.add(group(LESSON_LOAD, "L" + i));
    }
    return expected;
  }

  // The four variants of S6

  @Test
  void pinClashIsTheTwoPinsAndTheTeacherClashes() {
    Infeasible infeasible = InfeasibleInstances.pinClash(SEED);

    List<ConflictGroup> conflict = minimalConflict(infeasible.instance().problem());

    assertThat(conflict)
        .containsExactlyInAnyOrder(
            ConflictGroup.pin(new SessionId(infeasible.lessonIds().get(0), 0)),
            ConflictGroup.pin(new SessionId(infeasible.lessonIds().get(1), 0)),
            group(TEACHER_CLASHES, infeasible.teacherIds().get(0)));
  }

  @Test
  void blockWithoutCommonStartNamesTheBlockAndBothAvailabilities() {
    Infeasible infeasible = InfeasibleInstances.blockWithoutCommonStart(SEED);

    List<ConflictGroup> conflict = minimalConflict(infeasible.instance().problem());

    // H9 forces the other Lesson to be placed, so the load of one Lesson of the Block is enough.
    assertThat(conflict)
        .hasSize(4)
        .contains(
            group(BLOCK, infeasible.blockId().orElseThrow()),
            group(TEACHER_AVAILABILITY, infeasible.teacherIds().get(0)),
            group(TEACHER_AVAILABILITY, infeasible.teacherIds().get(1)))
        .containsAnyElementsOf(
            infeasible.lessonIds().stream().map(id -> group(LESSON_LOAD, id)).toList());
  }

  @Test
  void teacherWithoutDoubleStartIsTheAvailabilityAndTheLessonLoad() {
    Infeasible infeasible = InfeasibleInstances.teacherWithoutDoubleStart(SEED);

    List<ConflictGroup> conflict = minimalConflict(infeasible.instance().problem());

    // Any Double period of that Teacher will do, not only the one the fixture names.
    String teacherId = infeasible.teacherIds().get(0);
    assertThat(conflict)
        .hasSize(2)
        .contains(group(TEACHER_AVAILABILITY, teacherId))
        .containsAnyElementsOf(
            infeasible.instance().problem().lessons().stream()
                .filter(l -> l.teacherIds().contains(teacherId) && l.sessionLengths().contains(2))
                .map(l -> group(LESSON_LOAD, l.id()))
                .toList());
  }

  @Test
  void roomDemandIsEveryRequirementAndLoadAndTheRoomClashes() {
    Infeasible infeasible = InfeasibleInstances.roomDemandAboveRoomSlots(SEED);

    List<ConflictGroup> conflict = minimalConflict(infeasible.instance().problem());

    List<ConflictGroup> expected = new ArrayList<>();
    expected.add(group(ROOM_CLASHES, "computers"));
    for (String lessonId : infeasible.lessonIds()) {
      expected.add(group(ROOM_REQUIREMENT, lessonId));
      expected.add(group(LESSON_LOAD, lessonId));
    }
    assertThat(conflict).containsExactlyInAnyOrderElementsOf(expected);
  }

  @Test
  void feasibleSyntheticInstanceHasNoConflict() {
    Problem problem = SyntheticInstances.generate(SyntheticInstances.Size.SMALL, SEED).problem();

    Diagnosis diagnosis = diagnose(problem);

    assertThat(diagnosis.status()).isEqualTo(Diagnosis.Status.FEASIBLE);
    assertThat(diagnosis.conflict()).isEmpty();
  }

  static Stream<Arguments> variantsOnOtherSeeds() {
    Stream<Named<LongFunction<Infeasible>>> variants =
        Stream.of(
            Named.of("pin clash", InfeasibleInstances::pinClash),
            Named.of("block without common start", InfeasibleInstances::blockWithoutCommonStart),
            Named.of(
                "teacher without double start", InfeasibleInstances::teacherWithoutDoubleStart),
            Named.of("room demand", InfeasibleInstances::roomDemandAboveRoomSlots));
    return variants.flatMap(
        variant -> LongStream.rangeClosed(2, 4).mapToObj(seed -> Arguments.of(variant, seed)));
  }

  @ParameterizedTest(name = "{0}, seed {1}")
  @MethodSource("variantsOnOtherSeeds")
  void theConflictIsMinimalOnOtherSeedsToo(LongFunction<Infeasible> variant, long seed) {
    minimalConflict(variant.apply(seed).instance().problem());
  }

  // Handcrafted causes

  @Test
  void aHardSpreadRuleAgainstTheLoadOfItsLesson() {
    Problem problem =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .lesson("L1", "T", "A", 1, 1, 1)
            .hardSpread("twoDays", List.of("L1"), limit(0, 1, 0), limit(0, 1, 1, 2, 3, 4))
            .hardSpread("loose", List.of("L1"), limit(0, 3, 0))
            .softSpread("soft", 5, List.of("L1"), limit(0, 0, 0, 1, 2, 3, 4))
            .build();

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrder(group(SPREAD_RULE, "twoDays"), group(LESSON_LOAD, "L1"));
  }

  @Test
  void twoPinsClashingOnATeacher() {
    Problem problem =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .classGroup("B", 20)
            .lesson("L1", "T", "A", 1)
            .lesson("L2", "T", "B", 1)
            .pin("L1", 0, 0, 0)
            .pin("L2", 0, 0, 0)
            .build();

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrder(
            ConflictGroup.pin(new SessionId("L1", 0)),
            ConflictGroup.pin(new SessionId("L2", 0)),
            group(TEACHER_CLASHES, "T"));
  }

  @Test
  void pinOnAnUnavailableSlot() {
    Problem problem =
        problem()
            .teacher(new Teacher("T", "T", Set.of(new Slot(0, 0)), Set.of()))
            .classGroup("A", 20)
            .lesson("L1", "T", "A", 1)
            .pin("L1", 0, 0, 0)
            .build();

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrder(
            ConflictGroup.pin(new SessionId("L1", 0)), group(TEACHER_AVAILABILITY, "T"));
  }

  @Test
  void pinWhereTheSessionDoesNotFitConflictsByItself() {
    Problem problem =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .lesson("L1", "T", "A", 2)
            .pin("L1", 0, 0, 2) // crosses the Break
            .build();

    assertThat(minimalConflict(problem)).containsExactly(ConflictGroup.pin(new SessionId("L1", 0)));
  }

  @Test
  void twoLessonsOfAClassGroupInOneSlot() {
    Problem problem =
        oneSlot()
            .teacher("T")
            .teacher("U")
            .classGroup("G", 30)
            .lesson("L1", "T", "G", 1)
            .lesson("L2", "U", "G", 1)
            .build();

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrder(
            group(LESSON_LOAD, "L1"), group(LESSON_LOAD, "L2"), group(CLASS_GROUP_CLASHES, "G"));
  }

  @Test
  void noRoomLargeEnough() {
    assertThat(minimalConflict(labLesson().room("R1", 10, "lab").build()))
        .containsExactlyInAnyOrder(group(LESSON_LOAD, "L1"), group(ROOM_REQUIREMENT, "L1"));
  }

  @Test
  void noRoomAtAllNamesTheRequirement() {
    assertThat(minimalConflict(labLesson().build()))
        .containsExactlyInAnyOrder(group(LESSON_LOAD, "L1"), group(ROOM_REQUIREMENT, "L1"));
  }

  // Count overloads: no propagation over the clashes alone refutes 36 Sessions in 35 Slots.

  @Test
  void teacherLoadAboveTheSlotsIsEveryLoadAndTheTeacherClashes() {
    ProblemBuilder builder = week().teacher("T");
    IntStream.range(0, 36)
        .forEach(i -> builder.classGroup("G" + i, 20).lesson("L" + i, "T", "G" + i, 1));

    assertThat(minimalConflict(builder.build()))
        .containsExactlyInAnyOrderElementsOf(loadsAnd(36, group(TEACHER_CLASHES, "T")));
  }

  @Test
  void classGroupLoadAboveTheSlotsIsEveryLoadAndTheClassGroupClashes() {
    ProblemBuilder builder = week().classGroup("G", 20);
    IntStream.range(0, 36).forEach(i -> builder.teacher("T" + i).lesson("L" + i, "T" + i, "G", 1));

    assertThat(minimalConflict(builder.build()))
        .containsExactlyInAnyOrderElementsOf(loadsAnd(36, group(CLASS_GROUP_CLASHES, "G")));
  }

  @Test
  void teacherLoadAboveTheAvailableSlotsNamesTheAvailabilityToo() {
    Set<Slot> monday =
        IntStream.range(0, 6).mapToObj(p -> new Slot(0, p)).collect(Collectors.toSet());
    ProblemBuilder builder = week().teacher(new Teacher("T", "T", monday, Set.of()));
    IntStream.range(0, 30)
        .forEach(i -> builder.classGroup("G" + i, 20).lesson("L" + i, "T", "G" + i, 1));

    assertThat(minimalConflict(builder.build()))
        .containsExactlyInAnyOrderElementsOf(
            loadsAnd(30, group(TEACHER_CLASHES, "T"), group(TEACHER_AVAILABILITY, "T")));
  }

  // 16 Double periods where only 15 fit (one before the Break and two after it, per day): within
  // the counts, and a pigeonhole too hard to prove in the limit.
  @Test
  void theTimeLimitBoundsTheWholeDiagnosis() {
    ProblemBuilder builder = week().teacher("T");
    IntStream.range(0, 16)
        .forEach(i -> builder.classGroup("G" + i, 20).lesson("L" + i, "T", "G" + i, 2));
    Problem problem = builder.build();
    Duration limit = Duration.ofSeconds(2);

    long started = System.nanoTime();
    Diagnosis diagnosis = DIAGNOSER.diagnose(problem, new SolveOptions(limit));
    Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

    assertThat(diagnosis.minimal()).isFalse();
    // The tolerance covers building the model and CP-SAT noticing that its time is up.
    assertThat(elapsed).isLessThanOrEqualTo(limit.plusMillis(500));
  }

  private static List<ConflictGroup> loadsAnd(int lessons, ConflictGroup... causes) {
    List<ConflictGroup> expected = new ArrayList<>(List.of(causes));
    IntStream.range(0, lessons).forEach(i -> expected.add(group(LESSON_LOAD, "L" + i)));
    return expected;
  }

  /** 5 days of 7 periods: 35 Slots. */
  private static ProblemBuilder week() {
    return problem()
        .grid(
            new TimeGrid(
                List.of("Mon", "Tue", "Wed", "Thu", "Fri"),
                IntStream.rangeClosed(1, 7).mapToObj(p -> new Period("P" + p, p == 3)).toList()));
  }

  private static ProblemBuilder labLesson() {
    return problem()
        .teacher("T")
        .classGroup("A", 20)
        .lesson("L1", List.of("T"), List.of("A"), List.of(1), "lab");
  }

  private static ProblemBuilder oneSlot() {
    return problem()
        .grid(
            new TimeGrid(
                List.of("Mon"),
                IntStream.rangeClosed(1, 1).mapToObj(p -> new Period("P" + p, false)).toList()));
  }

  private static ConflictGroup group(Kind kind, String entityId) {
    return ConflictGroup.of(kind, entityId);
  }

  // Created once, so that loading the native library is not timed as part of a diagnosis.
  private static final CpSatDiagnoser DIAGNOSER = new CpSatDiagnoser();

  private static Diagnosis diagnose(Problem problem) {
    return DIAGNOSER.diagnose(problem, new SolveOptions(LIMIT));
  }

  /**
   * Diagnoses and checks PRD FR-4 by re-solving: the reported set is infeasible by itself, and
   * removing any one element makes it feasible.
   */
  private static List<ConflictGroup> minimalConflict(Problem problem) {
    long started = System.nanoTime();
    Diagnosis diagnosis = diagnose(problem);
    Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

    assertThat(diagnosis.status()).isEqualTo(Diagnosis.Status.CONFLICT_FOUND);
    assertThat(diagnosis.minimal()).isTrue();
    assertThat(elapsed).isLessThanOrEqualTo(LIMIT);
    List<ConflictGroup> conflict = diagnosis.conflict();
    assertThat(CpSatDiagnoser.solveEnforcing(problem, conflict, LIMIT))
        .isEqualTo(CpSolverStatus.INFEASIBLE);
    for (ConflictGroup removed : conflict) {
      List<ConflictGroup> rest = conflict.stream().filter(g -> !g.equals(removed)).toList();
      assertThat(CpSatDiagnoser.solveEnforcing(problem, rest, LIMIT))
          .as("without %s", removed)
          .isIn(CpSolverStatus.OPTIMAL, CpSolverStatus.FEASIBLE);
    }
    return conflict;
  }

  // Several Room types per Lesson

  @Test
  void aRoomNeededForTwoRolesOfASessionIsTheRequirementTheLoadAndTheRoomClashes() {
    Problem problem =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("G", 30, "gym")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym", "gym"))
            .build();

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrder(
            group(ROOM_REQUIREMENT, "L"), group(LESSON_LOAD, "L"), group(ROOM_CLASHES, "G"));
  }

  @Test
  void theRoomRequirementCoversTheSecondRole() {
    Problem problem =
        problem()
            .teacher("T")
            .classGroup("A", 20)
            .room("G", 30, "gym")
            .lesson("L", List.of("T"), List.of("A"), List.of(1), List.of("gym", "court"))
            .build();

    assertThat(minimalConflict(problem))
        .containsExactlyInAnyOrder(group(ROOM_REQUIREMENT, "L"), group(LESSON_LOAD, "L"));
  }
}
