package com.schooltimetable.engine.solver.greedy;

import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The incremental spread rule cost of the greedy against the Verifier, on random moves. */
class PartialTimetableSpreadTest {

  @Test
  void placingCostsWhatTheVerifierAddsAfterAnyPlacementsAndRemovals() {
    Random random = new Random(11);
    int costly = 0;
    for (int instance = 0; instance < 100; instance++) {
      Problem problem = random(random);
      PartialTimetable partial = new PartialTimetable(problem);
      Map<SessionId, Assignment> placed = new LinkedHashMap<>();
      for (int step = 0; step < 40; step++) {
        Session session = problem.sessions().get(random.nextInt(problem.sessions().size()));
        if (placed.remove(session.id()) != null) {
          partial.remove(session);
          continue;
        }
        Slot start = new Slot(random.nextInt(3), random.nextInt(3));
        long before = score(problem, placed);
        long increase = partial.place(session, start, Optional.empty());
        placed.put(session.id(), new Assignment(session.id(), start, Optional.empty()));
        assertThat(increase)
            .as("instance %d step %d", instance, step)
            .isEqualTo(score(problem, placed) - before);
        costly += increase != 0 ? 1 : 0;
      }
    }
    assertThat(costly).isGreaterThan(100);
  }

  /** Spread rules are the only Soft term, as the weights are zero. */
  private static long score(Problem problem, Map<SessionId, Assignment> placed) {
    return TimetableVerifier.verify(problem, new Timetable(new ArrayList<>(placed.values())))
        .softScore()
        .total();
  }

  private static Problem random(Random random) {
    ProblemBuilder builder =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed"),
                    IntStream.rangeClosed(1, 3)
                        .mapToObj(p -> new Period("P" + p, false))
                        .toList()));
    for (int i = 0; i < 3; i++) {
      builder.teacher("T" + i).classGroup("G" + i, 20).lesson("L" + i, "T" + i, "G" + i, 1, 1, 1);
    }
    for (int r = 0; r < 3; r++) {
      List<String> ids =
          IntStream.range(0, 3).filter(i -> random.nextBoolean()).mapToObj(i -> "L" + i).toList();
      SpreadRule.Limit[] limits = new SpreadRule.Limit[1 + random.nextInt(3)];
      for (int s = 0; s < limits.length; s++) {
        Integer[] days =
            IntStream.range(0, 3).filter(d -> random.nextBoolean()).boxed().toArray(Integer[]::new);
        limits[s] = limit(random.nextInt(3), random.nextInt(4), days);
      }
      // A hard rule must add nothing to the cost.
      if (random.nextInt(4) == 0) {
        builder.hardSpread("R" + r, ids, limits);
      } else {
        builder.softSpread("R" + r, 1 + random.nextInt(9), ids, limits);
      }
    }
    return builder.build();
  }
}
