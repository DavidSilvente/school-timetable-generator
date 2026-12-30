package com.schooltimetable.engine.xhstt;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The XHSTT cost of a solution, as the format specification defines it. It shares nothing with the
 * engine's own model, verifier or solver.
 */
public final class XhsttEvaluator {

  private static final int NONE = -1;

  private final XhsttInstance instance;
  private final Map<String, Integer> timeIndex = new HashMap<>();
  private final Map<String, BitSet> timeGroups = new HashMap<>();
  private final Map<String, List<Part>> parts = new LinkedHashMap<>();
  private final Map<String, int[]> attendance = new HashMap<>();
  private final Map<String, BitSet> busy = new HashMap<>();

  /** A solution event, with what XHSTT adds to it on reading already filled in. */
  private record Part(int duration, int start, List<String> resources) {}

  private XhsttEvaluator(XhsttInstance instance) {
    this.instance = instance;
  }

  /**
   * Evaluates a solution of an instance.
   *
   * @throws XhsttFormatException when XHSTT calls the solution illegal
   */
  public static XhsttCost evaluate(XhsttInstance instance, XhsttSolution solution) {
    XhsttEvaluator evaluator = new XhsttEvaluator(instance);
    evaluator.load(solution);
    return evaluator.cost();
  }

  private void load(XhsttSolution solution) {
    if (!solution.instance().equals(instance.id())) {
      throw new XhsttFormatException(
          "Solution of \"" + solution.instance() + "\", not of \"" + instance.id() + "\"");
    }
    for (String time : instance.times()) {
      timeIndex.put(time, timeIndex.size());
    }
    instance.timeGroups().forEach((id, times) -> timeGroups.put(id, bits(times)));
    countLoadingWork(solution);
    for (XhsttSolution.SolutionEvent event : solution.events()) {
      parts.computeIfAbsent(event.event(), id -> new ArrayList<>()).add(part(event));
    }
    for (XhsttInstance.Event event : instance.events().values()) {
      List<Part> own =
          parts.computeIfAbsent(
              event.id(), id -> List.of(new Part(event.duration(), NONE, preassigned(event))));
      long total = own.stream().mapToLong(Part::duration).sum();
      if (total != event.duration()) {
        throw new XhsttFormatException(
            "Event \"%s\": its solution events last %d, not %d"
                .formatted(event.id(), total, event.duration()));
      }
      own.forEach(this::attend);
    }
  }

  /**
   * Bounds what loading allocates and iterates, before any of it happens: each part copies the
   * resources of its event, walks them once per time and searches them for every assigned role. An
   * event absent from the solution only copies them.
   */
  private void countLoadingWork(XhsttSolution solution) {
    long work = 0;
    Set<String> present = new HashSet<>();
    for (XhsttSolution.SolutionEvent part : solution.events()) {
      XhsttInstance.Event event = instance.events().get(part.event());
      // An unknown event is rejected when its part is loaded.
      if (event != null) {
        present.add(event.id());
        work =
            countWork(work, event, Math.max(1, part.duration()) + (long) part.resources().size());
      }
    }
    for (XhsttInstance.Event event : instance.events().values()) {
      if (!present.contains(event.id())) {
        work = countWork(work, event, 1);
      }
    }
  }

  private static long countWork(long work, XhsttInstance.Event event, long stepsPerResource) {
    long total = work + (1 + event.resources().size()) * stepsPerResource;
    if (total > XhsttReader.MAX_WORK) {
      throw new XhsttFormatException(
          "Loading the solution needs more than %d steps of work".formatted(XhsttReader.MAX_WORK)
              + " (resources x (duration + assigned roles) over its solution events,"
              + " plus the resources of each absent event)");
    }
    return total;
  }

  private Part part(XhsttSolution.SolutionEvent solutionEvent) {
    XhsttInstance.Event event = instance.events().get(solutionEvent.event());
    String where = "Event \"" + solutionEvent.event() + "\"";
    if (event == null) {
      throw new XhsttFormatException(where + " is not in the instance");
    }
    int start = NONE;
    if (solutionEvent.time() != null) {
      Integer index = timeIndex.get(solutionEvent.time());
      if (index == null) {
        throw new XhsttFormatException(where + ": unknown time " + solutionEvent.time());
      }
      start = index;
    }
    if (solutionEvent.duration() < 1
        || (start != NONE && start + (long) solutionEvent.duration() > instance.times().size())) {
      throw new XhsttFormatException(where + ": a solution event runs outside the times");
    }
    List<String> resources = preassigned(event);
    solutionEvent.resources().forEach((role, id) -> assign(event, resources, role, id, where));
    return new Part(solutionEvent.duration(), start, resources);
  }

  private static List<String> preassigned(XhsttInstance.Event event) {
    List<String> resources = new ArrayList<>();
    event.resources().forEach(slot -> resources.add(slot.resource()));
    return resources;
  }

  private void assign(
      XhsttInstance.Event event, List<String> resources, String role, String id, String where) {
    int slot = slot(event, role);
    if (slot == NONE) {
      throw new XhsttFormatException(where + " has no resource with role " + role);
    }
    XhsttInstance.EventResource wanted = event.resources().get(slot);
    XhsttInstance.Resource resource = instance.resources().get(id);
    if (resource == null
        || !resource.type().equals(wanted.type())
        || (wanted.resource() != null && !wanted.resource().equals(id))) {
      throw new XhsttFormatException(where + ": " + id + " cannot take the role " + role);
    }
    resources.set(slot, id);
  }

  private static int slot(XhsttInstance.Event event, String role) {
    for (int i = 0; i < event.resources().size(); i++) {
      if (role.equals(event.resources().get(i).role())) {
        return i;
      }
    }
    return NONE;
  }

  private void attend(Part part) {
    if (part.start() == NONE) {
      return;
    }
    for (String resource : part.resources()) {
      if (resource != null) {
        int[] count = attendance.computeIfAbsent(resource, r -> new int[instance.times().size()]);
        BitSet times = busy.computeIfAbsent(resource, r -> new BitSet());
        for (int time = part.start(); time < part.start() + part.duration(); time++) {
          count[time]++;
          times.set(time);
        }
      }
    }
  }

  private XhsttCost cost() {
    long infeasibility = 0;
    long objective = 0;
    List<XhsttCost.ConstraintCost> costs = new ArrayList<>();
    for (XhsttConstraint constraint : instance.constraints()) {
      XhsttConstraint.Header header = constraint.header();
      long deviation = deviation(constraint);
      // Every cost function is Linear, so the points of application can be summed before weighting.
      long cost = header.weight() * deviation;
      if (header.required()) {
        infeasibility += cost;
      } else {
        objective += cost;
      }
      costs.add(
          new XhsttCost.ConstraintCost(
              header.id(),
              constraint.getClass().getSimpleName() + "Constraint",
              header.required(),
              deviation,
              cost));
    }
    return new XhsttCost(infeasibility, objective, costs);
  }

  private long deviation(XhsttConstraint constraint) {
    return switch (constraint) {
      case XhsttConstraint.AssignTime c ->
          c.events().stream()
              .flatMap(event -> parts.get(event).stream())
              .filter(part -> part.start() == NONE)
              .mapToLong(Part::duration)
              .sum();
      case XhsttConstraint.AssignResource c ->
          c.events().stream()
              .mapToLong(event -> durationWhere(event, c.role(), resource -> resource == null))
              .sum();
      case XhsttConstraint.PreferResources c ->
          c.events().stream()
              .mapToLong(event ->
                  durationWhere(
                      event,
                      c.role(),
                      resource -> resource != null && !c.resources().contains(resource)))
              .sum();
      case XhsttConstraint.SplitEvents c ->
          c.events().stream().mapToLong(event -> split(c, parts.get(event))).sum();
      case XhsttConstraint.SpreadEvents c ->
          c.eventGroups().stream().mapToLong(group -> spread(c, group)).sum();
      case XhsttConstraint.AvoidClashes c -> c.resources().stream().mapToLong(this::clashes).sum();
      case XhsttConstraint.AvoidUnavailableTimes c -> {
        BitSet unavailable = bits(c.times());
        yield c.resources().stream().mapToLong(resource -> busyWithin(resource, unavailable)).sum();
      }
      case XhsttConstraint.ClusterBusyTimes c ->
          c.resources().stream()
              .mapToLong(resource ->
                  outside(
                      c.timeGroups().stream()
                          .filter(g -> busyWithin(resource, timeGroups.get(g)) > 0)
                          .count(),
                      c.minimum(),
                      c.maximum()))
              .sum();
      case XhsttConstraint.LimitBusyTimes c ->
          c.resources().stream()
              .mapToLong(resource ->
                  c.timeGroups().stream()
                      .mapToLong(g -> busyWithin(resource, timeGroups.get(g)))
                      // A group in which the resource is idle costs nothing.
                      .filter(times -> times > 0)
                      .map(times -> outside(times, c.minimum(), c.maximum()))
                      .sum())
              .sum();
    };
  }

  /** The duration of the parts whose unpreassigned resource for {@code role} matches. */
  private long durationWhere(String eventId, String role, Predicate<String> matches) {
    XhsttInstance.Event event = instance.events().get(eventId);
    int slot = slot(event, role);
    if (slot == NONE || event.resources().get(slot).resource() != null) {
      return 0;
    }
    return parts.get(eventId).stream()
        .filter(part -> matches.test(part.resources().get(slot)))
        .mapToLong(Part::duration)
        .sum();
  }

  private static long split(XhsttConstraint.SplitEvents c, List<Part> parts) {
    long badDurations =
        parts.stream()
            .filter(p -> p.duration() < c.minimumDuration() || p.duration() > c.maximumDuration())
            .count();
    return badDurations + outside(parts.size(), c.minimumAmount(), c.maximumAmount());
  }

  private long spread(XhsttConstraint.SpreadEvents c, String eventGroup) {
    int[] starts = new int[instance.times().size()];
    for (String event : instance.eventGroups().get(eventGroup)) {
      for (Part part : parts.get(event)) {
        if (part.start() != NONE) {
          starts[part.start()]++;
        }
      }
    }
    long deviation = 0;
    for (XhsttConstraint.SpreadLimit limit : c.limits()) {
      long count = timeGroups.get(limit.timeGroup()).stream().mapToLong(t -> starts[t]).sum();
      deviation += outside(count, limit.minimum(), limit.maximum());
    }
    return deviation;
  }

  private long clashes(String resource) {
    long deviation = 0;
    for (int count : attendance.getOrDefault(resource, new int[0])) {
      deviation += Math.max(0, count - 1);
    }
    return deviation;
  }

  private long busyWithin(String resource, BitSet times) {
    BitSet both = (BitSet) times.clone();
    both.and(busy.getOrDefault(resource, new BitSet()));
    return both.cardinality();
  }

  private BitSet bits(Iterable<String> times) {
    BitSet bits = new BitSet();
    times.forEach(time -> bits.set(timeIndex.get(time)));
    return bits;
  }

  private static long outside(long value, int minimum, int maximum) {
    return Math.max(0, minimum - value) + Math.max(0, value - maximum);
  }
}
