package com.schooltimetable.engine.xhstt;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Subject;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TeacherLimit.Kind;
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
 * <p>Every event becomes a Lesson of one-period Sessions with one Room type per role to assign,
 * named after the role; a role that only a soft AssignResource asks to assign is left out, so that
 * the constraint never hardens the model. A preassigned resource that is never assigned is a Teacher; one that may
 * also be assigned adds a Room type to the Lesson. That role takes any Room of the type, so unless
 * the event preassigns them all, the Room is reported as dropped from AvoidClashes. A time at which
 * a Room is unavailable is a Lesson pinned there that holds it.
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
  private final Map<String, List<String>> openRoles = new HashMap<>();
  private final Map<String, String> roomTypes = new LinkedHashMap<>();
  private final Problem problem;
  private final List<Dropped> dropped = new ArrayList<>();

  /** The phases run in this order: each reads what the ones before it set. */
  private XhsttImport(XhsttInstance instance) {
    this.instance = instance;
    // 1. From the instance alone.
    this.periods = periods();
    collectRequiredUnavailableTimes();
    // 2. Sets the open roles and the Room types.
    collectRoomRoles();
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

  /** A Timetable of {@link #problem()} as a solution of the instance. */
  public XhsttSolution solution(Timetable timetable) {
    List<XhsttSolution.SolutionEvent> events = new ArrayList<>();
    for (Assignment assignment : timetable.assignments()) {
      String id = assignment.session().lessonId();
      if (instance.events().containsKey(id)) {
        Slot start = assignment.start();
        List<String> roles = openRoles.getOrDefault(id, List.of());
        Map<String, String> resources = new LinkedHashMap<>();
        for (int i = 0; i < roles.size(); i++) {
          resources.put(roles.get(i), assignment.roomIds().get(i));
        }
        events.add(
            new XhsttSolution.SolutionEvent(
                id, 1, instance.times().get(start.day() * periods + start.period()), resources));
      }
    }
    return new XhsttSolution(instance.id(), events);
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

  private void collectRoomRoles() {
    Map<String, Set<String>> byRole = new HashMap<>();
    for (XhsttInstance.Event event : instance.events().values()) {
      for (XhsttInstance.EventResource slot : event.resources()) {
        if (slot.resource() != null || optional(event.id(), slot.role())) {
          continue;
        }
        String role = slot.role();
        openRoles.computeIfAbsent(event.id(), e -> new ArrayList<>()).add(role);
        Set<String> rooms = allowed(event.id(), slot);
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
  }

  /** Whether the role of the event may stay unassigned at a cost: soft AssignResource only. */
  private boolean optional(String event, String role) {
    boolean soft = false;
    for (XhsttConstraint constraint : instance.constraints()) {
      if (constraint instanceof XhsttConstraint.AssignResource c
          && c.role().equals(role)
          && c.events().contains(event)) {
        if (c.header().required()) {
          return false;
        }
        soft = true;
      }
    }
    return soft;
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
      List<String> types = new ArrayList<>(openRoles.getOrDefault(event.id(), List.of()));
      held.forEach(room -> types.add(roomTypes.get(room)));
      lessons.add(
          new Lesson(
              event.id(),
              SUBJECT,
              own,
              attending,
              Collections.nCopies(event.duration(), 1),
              types));
    }
    List<Pin> pins = new ArrayList<>();
    roomTypes.forEach((room, type) -> close(room, type, teachers, classes, lessons, pins));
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
        List.of(),
        pins,
        SoftWeights.NONE,
        Optional.empty(),
        spreadRules());
  }

  /** One pinned Lesson per unavailable time, so that it adds nothing to the spread. */
  private void close(
      String room,
      String type,
      Map<String, Teacher> teachers,
      Map<String, StudentGroup> classes,
      List<Lesson> lessons,
      List<Pin> pins) {
    Set<String> closed = requiredUnavailableTimes.getOrDefault(room, Set.of());
    String holder = "closed~" + room;
    for (String time : instance.times()) {
      if (!closed.contains(time)) {
        continue;
      }
      teachers.put(holder, Teacher.of(holder));
      classes.put(holder, StudentGroup.classGroup(holder, 1));
      String id = holder + "~" + time;
      lessons.add(
          new Lesson(id, SUBJECT, List.of(holder), List.of(holder), List.of(1), Optional.of(type)));
      Slot slot = slots(Set.of(time)).iterator().next();
      pins.add(new Pin(new SessionId(id, 0), slot, Optional.of(room)));
    }
  }

  private Teacher teacher(String id) {
    Set<Slot> closed = slots(requiredUnavailableTimes.getOrDefault(id, Set.of()));
    return new Teacher(id, id, closed, Set.of(), undesiredSets(id), limits(id));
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

  /** One limit per ClusterBusyTimes or LimitBusyTimes naming the Teacher that means a maximum. */
  private List<TeacherLimit> limits(String teacher) {
    List<TeacherLimit> limits = new ArrayList<>();
    for (XhsttConstraint constraint : instance.constraints()) {
      switch (constraint) {
        case XhsttConstraint.ClusterBusyTimes c when meansMaximum(c.timeGroups(), c.minimum()) ->
            addLimits(limits, teacher, c.resources(), c.header(), Kind.DAYS, c.maximum());
        case XhsttConstraint.LimitBusyTimes c when meansMaximum(c.timeGroups(), c.minimum()) ->
            addLimits(
                limits, teacher, c.resources(), c.header(), Kind.PERIODS_PER_DAY, c.maximum());
        default -> {}
      }
    }
    return limits;
  }

  /** Weight 0 costs nothing, hard or soft. */
  private static void addLimits(
      List<TeacherLimit> limits,
      String teacher,
      List<String> resources,
      XhsttConstraint.Header header,
      Kind kind,
      int maximum) {
    if (header.weight() == 0) {
      return;
    }
    TeacherLimit limit =
        header.required()
            ? TeacherLimit.hard(kind, maximum)
            : TeacherLimit.soft(kind, maximum, header.weight());
    resources.stream().filter(teacher::equals).forEach(r -> limits.add(limit));
  }

  /** A Teacher limit counts each Day, and has no minimum. */
  private boolean meansMaximum(List<String> timeGroups, int minimum) {
    return minimum == 0
        && timeGroups.size() == instance.days().size()
        && Set.copyOf(timeGroups).equals(Set.copyOf(instance.days()));
  }

  /** How many of the resources of a busy-times constraint the Problem does not limit. */
  private long unlimited(List<String> resources, List<String> timeGroups, int minimum) {
    return meansMaximum(timeGroups, minimum)
        ? resources.stream()
            .filter(r -> problem.room(r).isPresent() || problem.studentSet(r).isPresent())
            .count()
        : resources.size();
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
              c.header().required()
                  ? 0
                  : c.events().stream().filter(e -> open(e, c.role())).count();
          case XhsttConstraint.PreferResources c ->
              c.header().required()
                  ? 0
                  : c.events().stream().filter(e -> open(e, c.role())).count();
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
          case XhsttConstraint.ClusterBusyTimes c ->
              unlimited(c.resources(), c.timeGroups(), c.minimum());
          case XhsttConstraint.LimitBusyTimes c ->
              unlimited(c.resources(), c.timeGroups(), c.minimum());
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
   * Teachers express hard and soft unavailability, Class groups soft only and Rooms hard only, not
   * for a role that need not take the preassigned Room; a resource no event uses is never busy.
   */
  private boolean dropsUnavailability(String resource, XhsttConstraint.Header header) {
    return (problem.room(resource).isPresent() && (!header.required() || heldByTypeOnly(resource)))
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
