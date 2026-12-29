package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.problem;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.BLOCK;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.CLASS_GROUP_CLASHES;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.LESSON_LOAD;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.ROOM_CLASHES;
import static com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind.ROOM_REQUIREMENT;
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
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup;
import com.schooltimetable.engine.solver.diagnosis.ConflictGroup.Kind;
import com.schooltimetable.engine.solver.diagnosis.Diagnosis;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CpSatDiagnoserTest {

  private static final Duration LIMIT = Duration.ofSeconds(10);
  private static final long SEED = 1;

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

  // Handcrafted causes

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
}
