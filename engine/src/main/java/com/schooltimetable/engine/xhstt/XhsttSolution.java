package com.schooltimetable.engine.xhstt;

import java.util.List;
import java.util.Map;

/** A solution of the instance named {@code instance}. */
public record XhsttSolution(String instance, List<SolutionEvent> events) {

  public XhsttSolution {
    events = List.copyOf(events);
  }

  /**
   * One part of an instance event.
   *
   * @param time the starting time id, or null when unassigned
   * @param resources assigned resource ids by role; preassigned resources may be omitted
   */
  public record SolutionEvent(
      String event, int duration, String time, Map<String, String> resources) {
    public SolutionEvent {
      resources = Map.copyOf(resources);
    }
  }
}
