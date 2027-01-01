package com.schooltimetable.engine.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The ways to give the roles of a Session their Rooms. */
public final class RoomChoices {

  private RoomChoices() {}

  /**
   * One Room per role from that role's candidates, no Room twice (H3), in the lexicographic order
   * of the candidates. Without roles, the single empty choice.
   *
   * <p>A partial choice is only extended when it can be completed, so the work grows with the
   * number of choices returned, not with the number of partial ones. That number can still be
   * large: k roles over n Rooms that serve them all have n!/(n-k)! choices.
   */
  public static List<List<String>> distinct(List<List<String>> candidatesByRole) {
    List<List<String>> choices = new ArrayList<>();
    if (completable(candidatesByRole, 0, Set.of())) {
      extend(candidatesByRole, new ArrayList<>(), new HashSet<>(), choices);
    }
    return choices;
  }

  /** Adds every completion of a choice that has at least one. */
  private static void extend(
      List<List<String>> candidatesByRole,
      List<String> choice,
      Set<String> taken,
      List<List<String>> choices) {
    if (choice.size() == candidatesByRole.size()) {
      choices.add(new ArrayList<>(choice));
      return;
    }
    for (String room : candidatesByRole.get(choice.size())) {
      if (taken.add(room)) {
        choice.add(room);
        if (completable(candidatesByRole, choice.size(), taken)) {
          extend(candidatesByRole, choice, taken, choices);
        }
        choice.removeLast();
        taken.remove(room);
      }
    }
  }

  /**
   * Whether the roles from {@code first} on can each take a different candidate that is not taken:
   * a bipartite matching, grown by augmenting paths.
   */
  private static boolean completable(
      List<List<String>> candidatesByRole, int first, Set<String> taken) {
    Map<String, Integer> roleOf = new HashMap<>();
    for (int role = first; role < candidatesByRole.size(); role++) {
      if (!match(candidatesByRole, role, new HashSet<>(taken), roleOf)) {
        return false;
      }
    }
    return true;
  }

  /** Gives the role a Room not yet visited, moving the roles that hold one where needed. */
  private static boolean match(
      List<List<String>> candidatesByRole,
      int role,
      Set<String> visited,
      Map<String, Integer> roleOf) {
    for (String room : candidatesByRole.get(role)) {
      if (visited.add(room)) {
        Integer holder = roleOf.get(room);
        if (holder == null || match(candidatesByRole, holder, visited, roleOf)) {
          roleOf.put(room, role);
          return true;
        }
      }
    }
    return false;
  }
}
