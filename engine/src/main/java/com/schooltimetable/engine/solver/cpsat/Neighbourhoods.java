package com.schooltimetable.engine.solver.cpsat;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Timetable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Chooses the Sessions that each step of the large neighbourhood search may move, taking turns:
 * random Sessions, their share adapted to the Problem, and all the Sessions of two random Days.
 */
final class Neighbourhoods {

  private static final double FIRST_SHARE = 0.5;
  private static final double GROWTH = 1.15;
  private static final int DAYS = 2;

  private final Problem problem;
  private final Random random = new Random(0);

  /** The share of the random steps. */
  private double share = FIRST_SHARE;

  private boolean byDays = true;

  Neighbourhoods(Problem problem) {
    this.problem = problem;
  }

  /** The Sessions the next step may move away from their start in {@code current}. */
  Set<SessionId> next(Timetable current) {
    byDays = !byDays;
    Map<SessionId, Assignment> assigned =
        current.assignments().stream()
            .collect(Collectors.toMap(Assignment::session, a -> a, (first, second) -> first));
    return byDays ? onRandomDays(assigned) : randomShare(assigned);
  }

  /** Whether a step that frees {@code free} is the whole Problem. */
  boolean isEverything(Set<SessionId> free) {
    return free.size() == problem.sessions().size();
  }

  /**
   * Adapts the share after a step: a larger one when a random step was too easy to gain anything, a
   * smaller one when it hit its time limit.
   *
   * @param quick whether it took less than half of its limit
   */
  void solved(boolean optimal, boolean improved, boolean quick) {
    if (byDays) {
      return;
    }
    if (!optimal) {
      share /= GROWTH;
    } else if (!improved && quick) {
      share = Math.min(1, share * GROWTH);
    }
  }

  private Set<SessionId> onRandomDays(Map<SessionId, Assignment> assigned) {
    List<Integer> days =
        new ArrayList<>(IntStream.range(0, problem.timeGrid().dayCount()).boxed().toList());
    Collections.shuffle(days, random);
    List<Integer> chosen = days.subList(0, Math.min(DAYS, days.size()));
    // Sessions of a Simultaneous block that are at the same time are on the same Day.
    return assigned.values().stream()
        .filter(a -> chosen.contains(a.start().day()))
        .map(Assignment::session)
        .collect(Collectors.toSet());
  }

  private Set<SessionId> randomShare(Map<SessionId, Assignment> assigned) {
    // The Sessions a Simultaneous block holds at one time can only move together (H9).
    Map<Object, List<SessionId>> units = new LinkedHashMap<>();
    for (Session session : problem.sessions()) {
      Object unit =
          problem
              .blockOf(session.lesson().id())
              .<Object>map(block ->
                  List.of(block.id(), session.length(), assigned.get(session.id()).start()))
              .orElse(session.id());
      units.computeIfAbsent(unit, u -> new ArrayList<>()).add(session.id());
    }
    List<List<SessionId>> shuffled = new ArrayList<>(units.values());
    Collections.shuffle(shuffled, random);
    long count = Math.max(1, Math.round(share * shuffled.size()));
    return shuffled.stream().limit(count).flatMap(List::stream).collect(Collectors.toSet());
  }
}
