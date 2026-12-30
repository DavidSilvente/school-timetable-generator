package com.schooltimetable.engine.xhstt;

import java.util.List;
import java.util.Set;

/**
 * The XHSTT constraint types the reader supports, all with the Linear cost function. A point of
 * application listed twice counts twice.
 */
public sealed interface XhsttConstraint {

  Header header();

  record Header(String id, boolean required, int weight) {}

  record AssignResource(Header header, List<String> events, String role)
      implements XhsttConstraint {}

  record AssignTime(Header header, List<String> events) implements XhsttConstraint {}

  record SplitEvents(
      Header header,
      List<String> events,
      int minimumDuration,
      int maximumDuration,
      int minimumAmount,
      int maximumAmount)
      implements XhsttConstraint {}

  record PreferResources(Header header, List<String> events, Set<String> resources, String role)
      implements XhsttConstraint {}

  record SpreadEvents(Header header, List<String> eventGroups, List<SpreadLimit> limits)
      implements XhsttConstraint {}

  record SpreadLimit(String timeGroup, int minimum, int maximum) {}

  record AvoidClashes(Header header, List<String> resources) implements XhsttConstraint {}

  record AvoidUnavailableTimes(Header header, List<String> resources, Set<String> times)
      implements XhsttConstraint {}

  record ClusterBusyTimes(
      Header header, List<String> resources, List<String> timeGroups, int minimum, int maximum)
      implements XhsttConstraint {}

  record LimitBusyTimes(
      Header header, List<String> resources, List<String> timeGroups, int minimum, int maximum)
      implements XhsttConstraint {}
}
