package com.schooltimetable.engine.instances;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.instances.InfeasibleInstances.Infeasible;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.verifier.HardViolation;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class InfeasibleInstancesTest {

  static Stream<Named<LongFunction<Infeasible>>> variants() {
    return Stream.of(
        Named.of("pin clash", InfeasibleInstances::pinClash),
        Named.of("block without common start", InfeasibleInstances::blockWithoutCommonStart),
        Named.of("teacher without double start", InfeasibleInstances::teacherWithoutDoubleStart),
        Named.of("room demand", InfeasibleInstances::roomDemandAboveRoomSlots));
  }

  @ParameterizedTest
  @MethodSource("variants")
  void plantedTimetableViolatesOnlyTheInjectedRule(LongFunction<Infeasible> variant) {
    LongStream.range(0, 10)
        .forEach(seed -> {
          Infeasible infeasible = variant.apply(seed);
          assertThat(
                  TimetableVerifier.verify(
                          infeasible.instance().problem(), infeasible.instance().planted())
                      .violations())
              .as("seed %d", seed)
              .isNotEmpty()
              .extracting(HardViolation::constraint)
              .containsOnly(infeasible.injected());
        });
  }

  @Test
  void pinClashPinsOneTeacherTwiceAtOneSlot() {
    Infeasible infeasible = InfeasibleInstances.pinClash(1);
    Problem problem = infeasible.instance().problem();

    assertThat(problem.pins()).hasSize(2);
    assertThat(problem.pins().get(0).start()).isEqualTo(problem.pins().get(1).start());
    assertThat(infeasible.lessonIds())
        .allSatisfy(id ->
            assertThat(problem.lesson(id).orElseThrow().teacherIds())
                .isEqualTo(infeasible.teacherIds()));
  }

  @Test
  void blockTeachersShareNoDoubleStart() {
    Infeasible infeasible = InfeasibleInstances.blockWithoutCommonStart(1);
    Problem problem = infeasible.instance().problem();

    assertThat(infeasible.blockId()).isPresent();
    assertThat(doubleStarts(problem, infeasible.teacherIds())).isEmpty();
    assertThat(infeasible.teacherIds())
        .allSatisfy(id -> assertThat(doubleStarts(problem, List.of(id))).isNotEmpty());
  }

  @Test
  void teacherLoadFitsTheAvailableSlotsButNoDoublePeriodDoes() {
    Infeasible infeasible = InfeasibleInstances.teacherWithoutDoubleStart(1);
    Problem problem = infeasible.instance().problem();
    String teacherId = infeasible.teacherIds().get(0);
    int load =
        problem.sessions().stream()
            .filter(s -> s.lesson().teacherIds().contains(teacherId))
            .mapToInt(Session::length)
            .sum();

    assertThat(35 - problem.teacher(teacherId).orElseThrow().unavailable().size())
        .isGreaterThanOrEqualTo(load);
    assertThat(doubleStarts(problem, infeasible.teacherIds())).isEmpty();
  }

  @Test
  void computerRoomDemandIsOnePeriodAboveItsRoomSlots() {
    Infeasible infeasible = InfeasibleInstances.roomDemandAboveRoomSlots(1);
    Problem problem = infeasible.instance().problem();

    assertThat(
            infeasible.lessonIds().stream()
                .map(id -> problem.lesson(id).orElseThrow())
                .flatMap(l -> l.sessions().stream())
                .mapToInt(Session::length)
                .sum())
        .isEqualTo(36);
    assertThat(infeasible.lessonIds())
        .containsExactlyElementsOf(
            problem.lessons().stream()
                .filter(l -> l.roomType().equals(java.util.Optional.of("computer room")))
                .map(Lesson::id)
                .toList());
  }

  private static List<Slot> doubleStarts(Problem problem, List<String> teacherIds) {
    TimeGrid grid = problem.timeGrid();
    List<Slot> starts = new ArrayList<>();
    for (int day = 0; day < grid.dayCount(); day++) {
      for (int period = 0; period < grid.periodCount(); period++) {
        Slot start = new Slot(day, period);
        if (grid.fits(start, 2)
            && teacherIds.stream()
                .map(id -> problem.teacher(id).orElseThrow())
                .map(Teacher::unavailable)
                .allMatch(u -> grid.occupied(start, 2).stream().noneMatch(u::contains))) {
          starts.add(start);
        }
      }
    }
    return starts;
  }
}
