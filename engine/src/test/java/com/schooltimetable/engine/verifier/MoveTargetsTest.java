package com.schooltimetable.engine.verifier;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.atRooms;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.verifier.MoveTargets.Target;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Which starts of the grid one Session can be moved to, the rest of the Timetable unchanged. */
class MoveTargetsTest {

  /** 2 days of 3 periods, with a Break after the 2nd period. */
  private static final TimeGrid GRID =
      new TimeGrid(
          List.of("Mon", "Tue"),
          List.of(new Period("P1", false), new Period("P2", true), new Period("P3", false)));

  private static ProblemBuilder school() {
    return problem().grid(GRID).teacher("T1").teacher("T2").classGroup("1A", 25);
  }

  private static List<Target> targets(Problem problem, String lessonId, Assignment... placed) {
    return MoveTargets.of(problem, new Timetable(List.of(placed)), new SessionId(lessonId, 0));
  }

  private static List<Slot> valid(List<Target> targets) {
    return targets.stream().filter(Target::valid).map(Target::start).toList();
  }

  private static List<Slot> allBut(Slot... excluded) {
    return List.of(slot(0, 0), slot(0, 1), slot(0, 2), slot(1, 0), slot(1, 1), slot(1, 2)).stream()
        .filter(s -> !List.of(excluded).contains(s))
        .toList();
  }

  private static Slot slot(int day, int period) {
    return new Slot(day, period);
  }

  private static ProblemBuilder labLesson(ProblemBuilder builder, String id, String teacherId) {
    return builder.lesson(
        new Lesson(
            id, "S", List.of(teacherId), List.of(id + "-group"), List.of(1), Optional.of("lab")));
  }

  @Test
  void everySlotOfTheGridIsListedInOrder() {
    Problem problem = school().lesson("L1", "T1", "1A", 1).build();

    List<Target> targets = targets(problem, "L1", at("L1", 0, 0, 0));

    assertThat(targets).extracting(Target::start).containsExactlyElementsOf(allBut());
    assertThat(targets).allMatch(t -> t.valid() && t.roomId().isEmpty());
  }

  @Test
  void aSlotWhereTheTeacherTeachesIsInvalid() {
    Problem problem =
        school()
            .classGroup("1B", 20)
            .lesson("L1", "T1", "1A", 1)
            .lesson("L2", "T1", "1B", 1)
            .build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0), at("L2", 0, 1, 1))))
        .isEqualTo(allBut(slot(1, 1)));
  }

  @Test
  void aSlotWhereTheStudentsAreBusyIsInvalid() {
    Problem problem =
        school()
            .subgroup("1A-fr", 12, "1A", "language")
            .lesson("L1", "T1", "1A", 1)
            .lesson("L2", "T2", "1A-fr", 1)
            .build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0), at("L2", 0, 0, 1))))
        .isEqualTo(allBut(slot(0, 1)));
  }

  @Test
  void aCurrentClashDoesNotInvalidateTheSlotsThatResolveIt() {
    Problem problem = school().lesson("L1", "T1", "1A", 1).lesson("L2", "T2", "1A", 1).build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0), at("L2", 0, 0, 0))))
        .isEqualTo(allBut(slot(0, 0)));
  }

  @Test
  void anUnavailableSlotIsInvalid() {
    Problem problem =
        problem()
            .grid(GRID)
            .teacher(new Teacher("T1", "T1", Set.of(slot(1, 2)), Set.of()))
            .classGroup("1A", 25)
            .lesson("L1", "T1", "1A", 1)
            .build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0)))).isEqualTo(allBut(slot(1, 2)));
  }

  @Test
  void aDoubleCannotCrossABreakOrTheEndOfTheDay() {
    Problem problem = school().lesson("L1", "T1", "1A", 2).build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0))))
        .containsExactly(slot(0, 0), slot(1, 0));
  }

  @Test
  void aDoubleIsInvalidWhenEitherOfItsPeriodsClashes() {
    Problem problem = school().lesson("L1", "T1", "1A", 2).lesson("L2", "T1", "1A", 1).build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0), at("L2", 0, 1, 1))))
        .containsExactly(slot(0, 0));
  }

  @Test
  void theCurrentRoomIsKeptWhenItServes() {
    ProblemBuilder builder =
        school().classGroup("L1-group", 20).room("A", 30, "lab").room("B", 30, "lab");
    Problem problem = labLesson(builder, "L1", "T1").build();

    assertThat(targets(problem, "L1", at("L1", 0, 0, 0, "B")))
        .allMatch(t -> t.valid() && t.roomId().equals(Optional.of("B")));
  }

  @Test
  void otherwiseTheFirstFreeCompatibleRoomIsProposed() {
    ProblemBuilder builder =
        school()
            .classGroup("L1-group", 20)
            .classGroup("L2-group", 20)
            .room("small", 10, "lab")
            .room("gym", 30, "gym")
            .room("A", 30, "lab")
            .room("B", 30, "lab");
    Problem problem = labLesson(labLesson(builder, "L1", "T1"), "L2", "T2").build();

    List<Target> targets = targets(problem, "L1", at("L1", 0, 0, 0, "B"), at("L2", 0, 0, 1, "B"));

    assertThat(targets.get(0).roomId()).contains("B");
    assertThat(targets.get(1)).isEqualTo(new Target(slot(0, 1), true, Optional.of("A")));
  }

  @Test
  void aSlotWithoutAFreeRoomIsInvalid() {
    ProblemBuilder builder =
        school().classGroup("L1-group", 20).classGroup("L2-group", 20).room("A", 30, "lab");
    Problem problem = labLesson(labLesson(builder, "L1", "T1"), "L2", "T2").build();

    List<Target> targets = targets(problem, "L1", at("L1", 0, 0, 0, "A"), at("L2", 0, 0, 1, "A"));

    assertThat(valid(targets)).isEqualTo(allBut(slot(0, 1)));
    assertThat(targets.get(1).roomId()).isEmpty();
  }

  @Test
  void withoutALargeEnoughRoomEverySlotIsInvalid() {
    ProblemBuilder builder = school().classGroup("L1-group", 20).room("small", 10, "lab");
    Problem problem = labLesson(builder, "L1", "T1").build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0, "small")))).isEmpty();
  }

  @Test
  void aPinnedSessionCanOnlyGoWhereItsPinSays() {
    ProblemBuilder builder =
        school().classGroup("L1-group", 20).room("A", 30, "lab").room("B", 30, "lab");
    Problem problem = labLesson(builder, "L1", "T1").pin("L1", 0, 1, 1, "B").build();

    List<Target> targets = targets(problem, "L1", at("L1", 0, 0, 0, "A"));

    assertThat(valid(targets)).containsExactly(slot(1, 1));
    assertThat(targets.get(4).roomId()).contains("B");
  }

  @Test
  void aSessionOfASimultaneousBlockCannotMoveAlone() {
    Problem problem =
        school()
            .subgroup("1A-fr", 12, "1A", "language")
            .subgroup("1A-de", 13, "1A", "language")
            .lesson("L1", "T1", "1A-fr", 1)
            .lesson("L2", "T2", "1A-de", 1)
            .block("B1", "L1", "L2")
            .build();

    assertThat(valid(targets(problem, "L1", at("L1", 0, 0, 0), at("L2", 0, 0, 0))))
        .containsExactly(slot(0, 0));
  }

  @Test
  void movesEveryRoleKeepingTheRoomsThatStillServe() {
    Problem problem =
        problem()
            .teacher("T")
            .teacher("U")
            .classGroup("G", 20)
            .classGroup("H", 20)
            .room("gym1", 30, "gym")
            .room("court1", 30, "court")
            .room("court2", 30, "court")
            .lesson("L", List.of("T"), List.of("G"), List.of(1), List.of("gym", "court"))
            .lesson("M", List.of("U"), List.of("H"), List.of(1), "court")
            .build();
    Timetable timetable =
        new Timetable(List.of(atRooms("L", 0, 0, 0, "gym1", "court1"), at("M", 0, 0, 1, "court1")));

    List<MoveTargets.Target> targets = MoveTargets.of(problem, timetable, new SessionId("L", 0));

    assertThat(targets.get(0).roomIds()).containsExactly("gym1", "court1");
    assertThat(targets.get(1).roomIds()).containsExactly("gym1", "court2");
  }
}
