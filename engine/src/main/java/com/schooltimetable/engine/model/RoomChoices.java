package com.schooltimetable.engine.model;

import java.util.ArrayList;
import java.util.List;

/** The ways to give the roles of a Session their Rooms. */
public final class RoomChoices {

  private RoomChoices() {}

  /**
   * One Room per role from that role's candidates, no Room twice (H3), in the lexicographic order
   * of the candidates. Without roles, the single empty choice.
   */
  public static List<List<String>> distinct(List<List<String>> candidatesByRole) {
    List<List<String>> choices = List.of(List.of());
    for (List<String> candidates : candidatesByRole) {
      List<List<String>> extended = new ArrayList<>();
      for (List<String> choice : choices) {
        for (String room : candidates) {
          if (!choice.contains(room)) {
            List<String> longer = new ArrayList<>(choice);
            longer.add(room);
            extended.add(longer);
          }
        }
      }
      choices = extended;
    }
    return choices;
  }
}
