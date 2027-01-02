package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Timetable;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Which Sessions each step of the neighbourhood search may move. */
class NeighbourhoodsTest {

  /** A Simultaneous block of two Lessons, at one Slot per Day, and a Lesson of its own. */
  private static final Problem PROBLEM =
      problem()
          .teacher("T1")
          .teacher("T2")
          .teacher("T3")
          .classGroup("G1", 20)
          .classGroup("G2", 20)
          .classGroup("G3", 20)
          .lesson("A", "T1", "G1", 1, 1, 1, 1, 1)
          .lesson("B", "T2", "G2", 1, 1, 1, 1, 1)
          .lesson("C", "T3", "G3", 1, 1, 1, 1, 1)
          .block("AB", "A", "B")
          .build();

  /** The Sessions of B are in the opposite order of Days, so equal indices are not together. */
  private static final Timetable TIMETABLE =
      new Timetable(
          List.of(
              at("A", 0, 0, 0),
              at("A", 1, 1, 0),
              at("A", 2, 2, 0),
              at("A", 3, 3, 0),
              at("A", 4, 4, 0),
              at("B", 0, 4, 0),
              at("B", 1, 3, 0),
              at("B", 2, 2, 0),
              at("B", 3, 1, 0),
              at("B", 4, 0, 0),
              at("C", 0, 0, 1),
              at("C", 1, 1, 1),
              at("C", 2, 2, 1),
              at("C", 3, 3, 1),
              at("C", 4, 4, 1)));

  @Test
  void sessionsThatABlockHoldsTogetherAreFreedTogether() {
    Neighbourhoods neighbourhoods = new Neighbourhoods(PROBLEM);
    for (int step = 0; step < 50; step++) {
      Set<SessionId> free = neighbourhoods.next(TIMETABLE);
      assertThat(daysOf("A", free)).as("step %d", step).isEqualTo(daysOf("B", free));
    }
  }

  @Test
  void everySecondStepFreesAllTheSessionsOfTwoDays() {
    Neighbourhoods neighbourhoods = new Neighbourhoods(PROBLEM);
    for (int step = 0; step < 10; step++) {
      neighbourhoods.next(TIMETABLE);
      Set<SessionId> free = neighbourhoods.next(TIMETABLE);
      assertThat(free).as("step %d", step).hasSize(6);
      assertThat(daysOf("A", free)).as("step %d", step).hasSize(2).isEqualTo(daysOf("C", free));
    }
  }

  private static Set<Integer> daysOf(String lessonId, Set<SessionId> sessions) {
    return TIMETABLE.assignments().stream()
        .filter(a -> a.session().lessonId().equals(lessonId) && sessions.contains(a.session()))
        .map(Assignment::start)
        .map(start -> start.day())
        .collect(Collectors.toSet());
  }
}
