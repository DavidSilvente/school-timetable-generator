package com.schooltimetable.engine.xhstt;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Subject;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.model.UndesiredSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The part of an XHSTT instance that the engine's model expresses, as a {@link Problem}; see
 * docs/xhstt.md for the mapping.
 *
 * <p>Every event becomes a Lesson of one-period Sessions. A session holds one Room, so an event
 * keeps at most one role to assign. A preassigned resource that is never assigned is a Teacher; one
 * that may also be assigned is held by a placeholder Lesson in a Simultaneous block with the event.
 * The placeholder takes any Room of that type, so unless the event preassigns them all, the Room is
 * reported as dropped from AvoidClashes.
 */
public final class XhsttImport {

  private static final String CLASS = "Class";
  private static final String SUBJECT = "xhstt";

  /**
   * A constraint the Problem does not express, completely or in part.
   *
   * @param points how many of its points of application are not expressed
   */
  public record Dropped(String constraint, String type, boolean required, int weight, int points) {}

  private final XhsttInstance instance;
  private final int periods;
  private final Map<String, Set<String>> requiredUnavailableTimes = new HashMap<>();
  private final Map<String, String> keptRole = new HashMap<>();
  private final Map<String, String> roomTypes = new LinkedHashMap<>();
  private final Problem problem;
  private final List<Dropped> dropped = new ArrayList<>();

  /** The phases run in this order: each reads what the ones before it set. */
  private XhsttImport(XhsttInstance instance) {
    this.instance = instance;
    // 1. From the instance alone.
    this.periods = periods();
    collectRequiredUnavailableTimes();
    // 2. Needs the unavailable times; sets the kept roles and the Room types.
    chooseRoomRoles();
    // 3. Needs the Room types.
    requireAvoidClashes();
    // 4. Needs all of the above.
    this.problem = build();
    // 5. Needs the Problem, to tell what it does not express.
    instance.constraints().forEach(this::report);
  }

  /**
   * Maps an instance.
   *
   * @throws XhsttFormatException when the instance has a shape the mapping cannot express at all
   */
  public static XhsttImport of(XhsttInstance instance) {
    return new XhsttImport(instance);
  }

  public Problem problem() {
    return problem;
  }

  /** In the order of the instance's constraints. */
  public List<Dropped> dropped() {
    return Collections.unmodifiableList(dropped);
  }

  /** A Timetable of {@link #problem()} as a solution of the instance, dropped roles left open. */
  public XhsttSolution solution(Timetable timetable) {
    List<XhsttSolution.SolutionEvent> events = new ArrayList<>();
    for (Assignment assignment : timetable.assignments()) {
      String id = assignment.session().lessonId();
      if (instance.events().containsKey(id)) {
        Slot start = assignment.start();
        Map<String, String> resources =
            assignment.roomId().map(room -> Map.of(keptRole.get(id), room)).orElse(Map.of());
        events.add(
            new XhsttSolution.SolutionEvent(
                id, 1, instance.times().get(start.day() * periods + start.period()), resources));
      }
    }
    return new XhsttSolution(instance.id(), events);
  }

  /**
   * Fills the dropped room roles of a {@link #solution} with a Room that is free and available at
   * that time, where there is one. Nothing is moved.
   */
  public XhsttSolution assignDroppedRoles(XhsttSolution solution) {
    Map<String, Set<String>> taken = new HashMap<>();
    for (XhsttSolution.SolutionEvent part : solution.events()) {
      Set<String> at = taken.computeIfAbsent(part.time(), t -> new HashSet<>());
      at.addAll(part.resources().values());
      for (XhsttInstance.EventResource slot : instance.events().get(part.event()).resources()) {
        if (slot.resource() != null) {
          at.add(slot.resource());
        }
      }
    }
    List<XhsttSolution.SolutionEvent> events = new ArrayList<>();
    for (XhsttSolution.SolutionEvent part : solution.events()) {
      Map<String, String> resources = new LinkedHashMap<>(part.resources());
      for (XhsttInstance.EventResource slot : instance.events().get(part.event()).resources()) {
        if (slot.resource() == null && !slot.role().equals(keptRole.get(part.event()))) {
          for (String room : allowed(part.event(), slot)) {
            if (!requiredUnavailableTimes.getOrDefault(room, Set.of()).contains(part.time())
                && taken.get(part.time()).add(room)) {
              resources.put(slot.role(), room);
              break;
            }
          }
        }
      }
      events.add(
          new XhsttSolution.SolutionEvent(part.event(), part.duration(), part.time(), resources));
    }
    return new XhsttSolution(solution.instance(), events);
  }

  private void collectRequiredUnavailableTimes() {
    for (XhsttConstraint constraint : instance.constraints()) {
      if (constraint instanceof XhsttConstraint.AvoidUnavailableTimes c && c.header().required()) {
        for (String resource : c.resources()) {
          requiredUnavailableTimes
              .computeIfAbsent(resource, r -> new HashSet<>())
              .addAll(c.times());
        }
      }
    }
  }

  private int periods() {
    List<String> inDayOrder =
        instance.days().stream().flatMap(d -> instance.timeGroups().get(d).stream()).toList();
    int count = instance.days().isEmpty() ? 0 : instance.times().size() / instance.days().size();
    if (!inDayOrder.equals(instance.times())
        || instance.days().stream().anyMatch(d -> instance.timeGroups().get(d).size() != count)) {
      throw unsupported("the Days must split the times into equal consecutive parts");
    }
    return count;
  }

  /** The resources an open slot may take: the hard PreferResources, else all of its type. */
  private Set<String> allowed(String event, XhsttInstance.EventResource slot) {
    Set<String> allowed = new TreeSet<>();
    instance.resources().values().stream()
        .filter(r -> r.type().equals(slot.type()))
        .forEach(r -> allowed.add(r.id()));
    for (XhsttConstraint constraint : instance.constraints()) {
      if (constraint instanceof XhsttConstraint.PreferResources c
          && c.header().required()
          && c.role().equals(slot.role())
          && c.events().contains(event)) {
        allowed.retainAll(c.resources());
      }
    }
    return allowed;
  }

  /**
   * Keeps, per event, the open role whose rooms are unavailable the least; ties go to the first.
   */
  private void chooseRoomRoles() {
    Map<String, Set<String>> byRole = new HashMap<>();
    for (XhsttInstance.Event event : instance.events().values()) {
      XhsttInstance.EventResource kept = null;
      long fewest = Long.MAX_VALUE;
      for (XhsttInstance.EventResource slot : event.resources()) {
        if (slot.resource() != null) {
          continue;
        }
        long closed =
            allowed(event.id(), slot).stream()
                .mapToLong(r -> requiredUnavailableTimes.getOrDefault(r, Set.of()).size())
                .sum();
        if (closed < fewest) {
          fewest = closed;
          kept = slot;
        }
      }
      if (kept == null) {
        continue;
      }
      String role = kept.role();
      keptRole.put(event.id(), role);
      Set<String> rooms = allowed(event.id(), kept);
      byRole.putIfAbsent(role, rooms);
      if (!byRole.get(role).equals(rooms)) {
        throw unsupported("role " + role + " allows different rooms in different events");
      }
      for (String room : rooms) {
        String other = roomTypes.put(room, role);
        if (other != null && !other.equals(role)) {
          throw unsupported("room " + room + " would need two types: " + other + " and " + role);
        }
      }
    }
  }

  /** H1–H3 always hold, so a resource allowed to clash cannot be expressed. */
  private void requireAvoidClashes() {
    Set<String> covered = new HashSet<>();
    for (XhsttConstraint constraint : instance.constraints()) {
      if (constraint instanceof XhsttConstraint.AvoidClashes c && c.header().required()) {
        covered.addAll(c.resources());
      }
    }
    Set<String> used = new LinkedHashSet<>(roomTypes.keySet());
    for (XhsttInstance.Event event : instance.events().values()) {
      event.resources().stream()
          .filter(slot -> slot.resource() != null)
          .forEach(slot -> used.add(slot.resource()));
    }
    used.removeAll(covered);
    if (!used.isEmpty()) {
      throw unsupported("resources without a required AvoidClashes: " + used);
    }
  }

  /** The limits as Day sets, when every time group of the constraint is made of whole Days. */
  private Optional<List<SpreadRule.Limit>> dayLimits(XhsttConstraint.SpreadEvents c) {
    List<SpreadRule.Limit> limits = new ArrayList<>();
    for (XhsttConstraint.SpreadLimit limit : c.limits()) {
      Set<Slot> slots = slots(new HashSet<>(instance.timeGroups().get(limit.timeGroup())));
      Set<Integer> days = slots.stream().map(Slot::day).collect(Collectors.toSet());
      if (slots.size() != days.size() * periods) {
        return Optional.empty();
      }
      limits.add(new SpreadRule.Limit(days, limit.minimum(), limit.maximum()));
    }
    return Optional.of(limits);
  }

  /** One rule per event group of each SpreadEvents, hard or with its weight; 0 costs nothing. */
  private List<SpreadRule> spreadRules() {
    List<SpreadRule> rules = new ArrayList<>();
    for (XhsttConstraint constraint : instance.constraints()) {
      if (constraint instanceof XhsttConstraint.SpreadEvents c && c.header().weight() > 0) {
        dayLimits(c)
            .ifPresent(limits -> {
              for (String group : new LinkedHashSet<>(c.eventGroups())) {
                // A point of application listed twice counts twice.
                int times = Collections.frequency(c.eventGroups(), group);
                rules.add(
                    new SpreadRule(
                        c.header().id() + "/" + group,
                        instance.eventGroups().get(group),
                        limits,
                        c.header().required()
                            ? OptionalInt.empty()
                            : OptionalInt.of(Math.multiplyExact(c.header().weight(), times))));
              }
            });
      }
    }
    return rules;
  }

  private Problem build() {
    TimeGrid grid =
        new TimeGrid(
            instance.days(),
            IntStream.rangeClosed(1, periods)
                .mapToObj(p -> new Period(Integer.toString(p), false))
                .toList());
    Map<String, Teacher> teachers = new LinkedHashMap<>();
    Map<String, StudentGroup> classes = new LinkedHashMap<>();
    List<Lesson> lessons = new ArrayList<>();
    List<SimultaneousBlock> blocks = new ArrayList<>();
    for (XhsttInstance.Event event : instance.events().values()) {
      List<String> own = new ArrayList<>();
      List<String> attending = new ArrayList<>();
      List<String> held = new ArrayList<>();
      for (XhsttInstance.EventResource slot : event.resources()) {
        String id = slot.resource();
        if (id == null) {
          continue;
        }
        if (roomTypes.containsKey(id)) {
          held.add(id);
        } else if (instance.resources().get(id).type().equals(CLASS)) {
          classes.put(id, classGroup(id));
          attending.add(id);
        } else {
          teachers.put(id, teacher(id));
          own.add(id);
        }
      }
      List<Integer> lengths = Collections.nCopies(event.duration(), 1);
      lessons.add(
          new Lesson(
              event.id(),
              SUBJECT,
              own,
              attending,
              lengths,
              Optional.ofNullable(keptRole.get(event.id()))));
      List<String> block = new ArrayList<>(List.of(event.id()));
      for (String room : held) {
        String holder = event.id() + "~" + room;
        teachers.put(holder, Teacher.of(holder));
        classes.put(holder, StudentGroup.classGroup(holder, 1));
        lessons.add(
            new Lesson(
                holder,
                SUBJECT,
                List.of(holder),
                List.of(holder),
                lengths,
                Optional.of(roomTypes.get(room))));
        block.add(holder);
      }
      if (block.size() > 1) {
        blocks.add(new SimultaneousBlock(event.id(), block));
      }
    }
    // XHSTT has no capacities: every Room takes any audience.
    List<Room> rooms =
        roomTypes.entrySet().stream()
            .map(e -> Room.of(e.getKey(), Math.max(1, classes.size()), e.getValue()))
            .toList();
    return new Problem(
        grid,
        List.copyOf(teachers.values()),
        List.copyOf(classes.values()),
        rooms,
        List.of(new Subject(SUBJECT, SUBJECT)),
        lessons,
        blocks,
        List.of(),
        SoftWeights.NONE,
        Optional.empty(),
        spreadRules());
  }

  private Teacher teacher(String id) {
    Set<Slot> closed = slots(requiredUnavailableTimes.getOrDefault(id, Set.of()));
    return new Teacher(id, id, closed, Set.of(), undesiredSets(id));
  }

  private StudentGroup classGroup(String id) {
    return new StudentGroup(id, id, 1, Optional.empty(), Optional.empty(), undesiredSets(id));
  }

  /** One set per soft AvoidUnavailableTimes naming the resource; weight 0 costs nothing. */
  private List<UndesiredSet> undesiredSets(String resource) {
    List<UndesiredSet> sets = new ArrayList<>();
    for (XhsttConstraint constraint : instance.constraints()) {
      if (constraint instanceof XhsttConstraint.AvoidUnavailableTimes c
          && !c.header().required()
          && c.header().weight() > 0) {
        c.resources().stream()
            .filter(resource::equals)
            .forEach(r -> sets.add(new UndesiredSet(slots(c.times()), c.header().weight())));
      }
    }
    return sets;
  }

  private Set<Slot> slots(Set<String> times) {
    Set<Slot> slots = new HashSet<>();
    for (String time : times) {
      int index = instance.times().indexOf(time);
      slots.add(new Slot(index / periods, index % periods));
    }
    return slots;
  }

  private void report(XhsttConstraint constraint) {
    long points =
        switch (constraint) {
          case XhsttConstraint.AssignTime c -> 0;
          case XhsttConstraint.AvoidClashes c ->
              c.resources().stream().filter(this::heldByTypeOnly).count();
          case XhsttConstraint.AssignResource c ->
              c.events().stream()
                  .filter(e -> open(e, c.role()) && !c.role().equals(keptRole.get(e)))
                  .count();
          case XhsttConstraint.PreferResources c ->
              c.events().stream()
                  .filter(e ->
                      open(e, c.role())
                          && !(c.header().required() && c.role().equals(keptRole.get(e))))
                  .count();
          case XhsttConstraint.SplitEvents c ->
              c.events().stream()
                  .map(instance.events()::get)
                  .filter(e ->
                      c.minimumDuration() > 1
                          || c.maximumDuration() < 1
                          || e.duration() < c.minimumAmount()
                          || e.duration() > c.maximumAmount())
                  .count();
          case XhsttConstraint.SpreadEvents c ->
              dayLimits(c).isPresent() ? 0 : c.eventGroups().size();
          case XhsttConstraint.AvoidUnavailableTimes c ->
              c.resources().stream()
                  .filter(r -> !c.times().isEmpty() && dropsUnavailability(r, c.header()))
                  .count();
          case XhsttConstraint.ClusterBusyTimes c -> c.resources().size();
          case XhsttConstraint.LimitBusyTimes c -> c.resources().size();
        };
    if (points > 0) {
      XhsttConstraint.Header header = constraint.header();
      dropped.add(
          new Dropped(
              header.id(),
              elementName(constraint),
              header.required(),
              header.weight(),
              Math.toIntExact(points)));
    }
  }

  /** Whether some event preassigns this Room without preassigning every Room of its type. */
  private boolean heldByTypeOnly(String resource) {
    String type = roomTypes.get(resource);
    if (type == null) {
      return false;
    }
    List<String> ofType =
        roomTypes.keySet().stream().filter(r -> roomTypes.get(r).equals(type)).toList();
    return instance.events().values().stream()
        .map(e -> e.resources().stream().map(XhsttInstance.EventResource::resource).toList())
        .anyMatch(held -> held.contains(resource) && !held.containsAll(ofType));
  }

  private static String elementName(XhsttConstraint constraint) {
    return switch (constraint) {
      case XhsttConstraint.AssignResource c -> "AssignResourceConstraint";
      case XhsttConstraint.AssignTime c -> "AssignTimeConstraint";
      case XhsttConstraint.SplitEvents c -> "SplitEventsConstraint";
      case XhsttConstraint.PreferResources c -> "PreferResourcesConstraint";
      case XhsttConstraint.SpreadEvents c -> "SpreadEventsConstraint";
      case XhsttConstraint.AvoidClashes c -> "AvoidClashesConstraint";
      case XhsttConstraint.AvoidUnavailableTimes c -> "AvoidUnavailableTimesConstraint";
      case XhsttConstraint.ClusterBusyTimes c -> "ClusterBusyTimesConstraint";
      case XhsttConstraint.LimitBusyTimes c -> "LimitBusyTimesConstraint";
    };
  }

  /**
   * Teachers express hard and soft unavailability, Class groups soft only; a resource no event uses
   * is never busy.
   */
  private boolean dropsUnavailability(String resource, XhsttConstraint.Header header) {
    return problem.room(resource).isPresent()
        || (header.required() && problem.studentSet(resource).isPresent());
  }

  private boolean open(String event, String role) {
    return instance.events().get(event).resources().stream()
        .anyMatch(slot -> slot.resource() == null && role.equals(slot.role()));
  }

  private static XhsttFormatException unsupported(String what) {
    return new XhsttFormatException("Cannot map the instance: " + what);
  }
}
