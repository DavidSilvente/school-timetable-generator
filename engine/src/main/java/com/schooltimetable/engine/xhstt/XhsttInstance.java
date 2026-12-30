package com.schooltimetable.engine.xhstt;

import java.util.List;
import java.util.Map;

/**
 * An XHSTT instance, with every reference already resolved.
 *
 * @param times time ids in chronological order
 * @param timeGroups the times of each time group (days included), in chronological order
 * @param days the ids of the time groups declared as days, in file order
 * @param resources resources by id, in file order
 * @param events instance events by id, in file order
 * @param eventGroups the events of each event group (courses included)
 */
public record XhsttInstance(
    String id,
    List<String> times,
    Map<String, List<String>> timeGroups,
    List<String> days,
    Map<String, Resource> resources,
    Map<String, Event> events,
    Map<String, List<String>> eventGroups,
    List<XhsttConstraint> constraints) {

  public record Resource(String id, String type) {}

  public record Event(String id, int duration, List<EventResource> resources) {
    public Event {
      resources = List.copyOf(resources);
    }
  }

  /**
   * One resource an event needs: preassigned when {@code resource} is not null, otherwise for the
   * solution to assign by {@code role}.
   */
  public record EventResource(String resource, String role, String type) {}
}
