package com.schooltimetable.engine.xhstt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.model.UndesiredSet;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.SoftPenalty;
import com.schooltimetable.engine.verifier.SoftScore;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Days Mon and Tue of two times each; classes C1 and C2, teachers T1 and T2, rooms G and P. */
class XhsttImportTest {

  private static final List<String> ALL = List.of("A", "B");

  private static XhsttConstraint.Header hard(String id) {
    return new XhsttConstraint.Header(id, true, 1);
  }

  private static XhsttConstraint.Header soft(String id) {
    return new XhsttConstraint.Header(id, false, 5);
  }

  private static final XhsttConstraint CLASHES =
      new XhsttConstraint.AvoidClashes(
          hard("clashes"), List.of("C1", "C2", "T1", "T2", "G1", "G2", "P1"));

  private static XhsttConstraint unavailable(
      XhsttConstraint.Header header, String resource, String... times) {
    return new XhsttConstraint.AvoidUnavailableTimes(header, List.of(resource), Set.of(times));
  }

  private static XhsttConstraint spread(
      XhsttConstraint.Header header, List<String> groups, String... timeGroups) {
    return new XhsttConstraint.SpreadEvents(
        header,
        groups,
        Arrays.stream(timeGroups).map(g -> new XhsttConstraint.SpreadLimit(g, 0, 1)).toList());
  }

  private static XhsttInstance.EventResource pre(String resource) {
    return new XhsttInstance.EventResource(resource, null, null);
  }

  private static XhsttInstance.EventResource open(String role) {
    return new XhsttInstance.EventResource(null, role, "Room");
  }

  private static XhsttInstance.Event event(
      String id, int duration, XhsttInstance.EventResource... resources) {
    return new XhsttInstance.Event(id, duration, List.of(resources));
  }

  private static XhsttInstance instance(
      List<XhsttInstance.Event> events, XhsttConstraint... constraints) {
    Map<String, XhsttInstance.Resource> resources = new LinkedHashMap<>();
    Stream.of("C1:Class", "C2:Class", "T1:Teacher", "T2:Teacher", "G1:Room", "G2:Room", "P1:Room")
        .map(s -> s.split(":"))
        .forEach(s -> resources.put(s[0], new XhsttInstance.Resource(s[0], s[1])));
    Map<String, XhsttInstance.Event> byId = new LinkedHashMap<>();
    Map<String, List<String>> groups = new LinkedHashMap<>();
    events.forEach(e -> {
      byId.put(e.id(), e);
      groups.put(e.id(), List.of(e.id()));
    });
    groups.put("both", ALL);
    List<XhsttConstraint> all = new ArrayList<>(List.of(constraints));
    all.add(CLASHES);
    return new XhsttInstance(
        "tiny",
        List.of("Mon1", "Mon2", "Tue1", "Tue2"),
        Map.of(
            "Mon", List.of("Mon1", "Mon2"),
            "Tue", List.of("Tue1", "Tue2"),
            "firsts", List.of("Mon1", "Tue1")),
        List.of("Mon", "Tue"),
        resources,
        byId,
        groups,
        all);
  }

  private static List<XhsttInstance.Event> plainEvents() {
    return List.of(event("A", 2, pre("C1"), pre("T1")), event("B", 1, pre("C2"), pre("T1")));
  }

  @Test
  void mapsTimesResourcesAndEventsWithoutDroppingExpressedConstraints() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(),
                new XhsttConstraint.AssignTime(hard("time"), ALL),
                new XhsttConstraint.SplitEvents(hard("split"), ALL, 1, 1, 1, 9),
                unavailable(hard("off"), "T1", "Tue2"),
                spread(hard("daily"), List.of("A"), "Mon", "Tue")));

    Problem problem = imported.problem();
    assertThat(problem.timeGrid().days()).containsExactly("Mon", "Tue");
    assertThat(problem.timeGrid().periodCount()).isEqualTo(2);
    assertThat(problem.teachers())
        .extracting(Teacher::id, Teacher::unavailable)
        .containsExactly(tuple("T1", Set.of(new Slot(1, 1))));
    assertThat(problem.studentSets()).extracting(StudentGroup::id).containsExactly("C1", "C2");
    assertThat(problem.lessons())
        .extracting(Lesson::id, Lesson::teacherIds, Lesson::studentSetIds, Lesson::sessionLengths)
        .containsExactly(
            tuple("A", List.of("T1"), List.of("C1"), List.of(1, 1)),
            tuple("B", List.of("T1"), List.of("C2"), List.of(1)));
    assertThat(problem.weights()).isEqualTo(SoftWeights.NONE);
    assertThat(problem.spreadRules())
        .containsExactly(new SpreadRule("daily/A", List.of("A"), daily(), OptionalInt.empty()));
    assertThat(imported.dropped()).isEmpty();
  }

  @Test
  void dropsAndCountsEveryConstraintTheModelCannotExpress() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(),
                unavailable(hard("classOff"), "C1", "Tue2"),
                new XhsttConstraint.ClusterBusyTimes(
                    soft("cluster"), List.of("T1", "T2"), List.of("Mon", "Tue"), 1, 1),
                new XhsttConstraint.LimitBusyTimes(
                    soft("limit"), List.of("T1"), List.of("Mon"), 0, 1),
                spread(soft("splitDay"), List.of("A", "B"), "Mon", "firsts"),
                new XhsttConstraint.SplitEvents(hard("doubles"), ALL, 2, 2, 1, 1)));

    assertThat(imported.dropped())
        .extracting(
            XhsttImport.Dropped::constraint,
            XhsttImport.Dropped::type,
            XhsttImport.Dropped::required,
            XhsttImport.Dropped::weight,
            XhsttImport.Dropped::points)
        .containsExactly(
            tuple("classOff", "AvoidUnavailableTimesConstraint", true, 1, 1),
            tuple("cluster", "ClusterBusyTimesConstraint", false, 5, 2),
            tuple("limit", "LimitBusyTimesConstraint", false, 5, 1),
            tuple("splitDay", "SpreadEventsConstraint", false, 5, 2),
            tuple("doubles", "SplitEventsConstraint", true, 1, 2));
    assertThat(imported.problem().teachers().getFirst().unavailable()).isEmpty();
    assertThat(imported.problem().weights()).isEqualTo(SoftWeights.NONE);
  }

  @Test
  void mapsSoftUnavailabilityToUndesiredSetsWithTheConstraintWeight() {
    List<XhsttInstance.Event> events =
        List.of(
            event("A", 2, pre("C1"), pre("T1")), event("B", 1, pre("C2"), pre("T1"), pre("P1")));
    XhsttImport imported =
        XhsttImport.of(
            instance(
                events,
                unavailable(new XhsttConstraint.Header("lastHour", false, 100), "C2", "Mon2"),
                unavailable(soft("classWish"), "C2", "Mon2", "Tue2"),
                unavailable(soft("teacherWish"), "T1", "Mon1"),
                unavailable(soft("pistaWish"), "P1", "Tue1"),
                unavailable(new XhsttConstraint.Header("free", false, 0), "C1", "Mon1")));

    assertThat(imported.dropped()).isEmpty();
    Problem problem = imported.problem();
    assertThat(problem.studentSet("C1").orElseThrow().undesiredSets()).isEmpty();
    assertThat(problem.studentSet("C2").orElseThrow().undesiredSets())
        .containsExactly(
            new UndesiredSet(Set.of(new Slot(0, 1)), 100),
            new UndesiredSet(Set.of(new Slot(0, 1), new Slot(1, 1)), 5));
    assertThat(problem.teacher("T1").orElseThrow().undesiredSets())
        .containsExactly(new UndesiredSet(Set.of(new Slot(0, 0)), 5));
    assertThat(problem.teacher("T1").orElseThrow().unavailable()).isEmpty();
    // A preassigned room that is never assigned is a Teacher, so it is mapped as one.
    assertThat(problem.teacher("P1").orElseThrow().undesiredSets())
        .containsExactly(new UndesiredSet(Set.of(new Slot(1, 0)), 5));
  }

  @Test
  void reportsSoftUnavailabilityOnARoomAsDropped() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                List.of(event("A", 1, pre("C1"), pre("T1"), open("Gym"))),
                new XhsttConstraint.PreferResources(
                    hard("gyms"), List.of("A"), Set.of("G1", "G2"), "Gym"),
                unavailable(soft("roomWish"), "G1", "Tue2")));

    assertThat(imported.dropped())
        .containsExactly(
            new XhsttImport.Dropped("roomWish", "AvoidUnavailableTimesConstraint", false, 5, 1));
  }

  @Test
  void dropsHardButNotSoftUnavailabilityOfAClassGroup() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(),
                unavailable(hard("classOff"), "C1", "Mon1"),
                unavailable(soft("classWish"), "C1", "Tue2")));

    assertThat(imported.dropped())
        .containsExactly(
            new XhsttImport.Dropped("classOff", "AvoidUnavailableTimesConstraint", true, 1, 1));
    assertThat(imported.problem().studentSet("C1").orElseThrow().undesiredSets())
        .containsExactly(new UndesiredSet(Set.of(new Slot(1, 1)), 5));
  }

  @Test
  void mapsEverySpreadOfWholeDaysToARulePerEventGroupWithItsWeight() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(),
                spread(hard("daily"), List.of("A"), "Mon", "Tue"),
                new XhsttConstraint.SpreadEvents(
                    soft("links"),
                    List.of("both", "B"),
                    List.of(new XhsttConstraint.SpreadLimit("Tue", 1, 2))),
                new XhsttConstraint.SpreadEvents(
                    new XhsttConstraint.Header("free", false, 0),
                    List.of("A"),
                    List.of(new XhsttConstraint.SpreadLimit("Mon", 1, 1)))));

    List<SpreadRule.Limit> tuesday = List.of(new SpreadRule.Limit(Set.of(1), 1, 2));
    assertThat(imported.problem().spreadRules())
        .containsExactly(
            new SpreadRule("daily/A", List.of("A"), daily(), OptionalInt.empty()),
            new SpreadRule("links/both", ALL, tuesday, OptionalInt.of(5)),
            new SpreadRule("links/B", List.of("B"), tuesday, OptionalInt.of(5)));
    assertThat(imported.problem().weights()).isEqualTo(SoftWeights.NONE);
    assertThat(imported.dropped()).isEmpty();
  }

  @Test
  void scoresEachSpreadConstraintAsTheEvaluatorDoes() {
    XhsttConstraint twice =
        new XhsttConstraint.SpreadEvents(
            soft("twice"),
            List.of("A", "A"),
            List.of(
                new XhsttConstraint.SpreadLimit("Mon", 0, 1),
                new XhsttConstraint.SpreadLimit("Tue", 1, 1)));
    XhsttConstraint together =
        new XhsttConstraint.SpreadEvents(
            new XhsttConstraint.Header("together", false, 100),
            List.of("both", "B"),
            List.of(new XhsttConstraint.SpreadLimit("Mon", 1, 1)));
    XhsttInstance instance = instance(plainEvents(), twice, together);
    XhsttImport imported = XhsttImport.of(instance);
    Timetable timetable =
        new Timetable(
            List.of(
                new Assignment(new SessionId("A", 0), new Slot(0, 0), Optional.empty()),
                new Assignment(new SessionId("A", 1), new Slot(0, 1), Optional.empty()),
                new Assignment(new SessionId("B", 0), new Slot(1, 0), Optional.empty())));

    VerificationReport report = TimetableVerifier.verify(imported.problem(), timetable);
    XhsttCost cost = XhsttEvaluator.evaluate(instance, imported.solution(timetable));

    assertThat(cost.constraints())
        .filteredOn(c -> c.type().equals("SpreadEventsConstraint"))
        .extracting(XhsttCost.ConstraintCost::id, XhsttCost.ConstraintCost::cost)
        .containsExactly(tuple("twice", 20L), tuple("together", 200L));
    for (String id : List.of("twice", "together")) {
      assertThat(
              report.softScore().penalties().stream()
                  .filter(p -> p.entityId().startsWith(id + "/"))
                  .mapToLong(SoftPenalty::cost)
                  .sum())
          .isEqualTo(id.equals("twice") ? 20 : 200);
    }
    assertThat(report.softScore().total()).isEqualTo(cost.objective());
  }

  private static List<SpreadRule.Limit> daily() {
    return List.of(new SpreadRule.Limit(Set.of(0), 0, 1), new SpreadRule.Limit(Set.of(1), 0, 1));
  }

  private static XhsttConstraint maxDays(
      XhsttConstraint.Header header, int maximum, String... resources) {
    return new XhsttConstraint.ClusterBusyTimes(
        header, List.of(resources), List.of("Mon", "Tue"), 0, maximum);
  }

  private static XhsttConstraint maxPerDay(
      XhsttConstraint.Header header, int maximum, String... resources) {
    return new XhsttConstraint.LimitBusyTimes(
        header, List.of(resources), List.of("Tue", "Mon"), 0, maximum);
  }

  @Test
  void mapsBusyTimeLimitsOnTeachersWithTheirWeights() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(),
                maxDays(soft("cluster"), 1, "T1", "T2"),
                maxPerDay(new XhsttConstraint.Header("limit", false, 100), 1, "T1"),
                maxPerDay(hard("cap"), 2, "T1"),
                maxDays(new XhsttConstraint.Header("free", false, 0), 0, "T1")));

    assertThat(imported.problem().teacher("T1").orElseThrow().limits())
        .containsExactly(
            TeacherLimit.soft(TeacherLimit.Kind.DAYS, 1, 5),
            TeacherLimit.soft(TeacherLimit.Kind.PERIODS_PER_DAY, 1, 100),
            TeacherLimit.hard(TeacherLimit.Kind.PERIODS_PER_DAY, 2));
    // T2 teaches nothing, so it is never busy and no maximum can cost it.
    assertThat(imported.dropped()).isEmpty();
  }

  @Test
  void dropsBusyTimeLimitsItCannotExpress() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(),
                maxDays(soft("onClass"), 1, "C1", "T1"),
                new XhsttConstraint.LimitBusyTimes(
                    soft("someTimes"), List.of("T1"), List.of("Mon", "firsts"), 0, 1),
                new XhsttConstraint.ClusterBusyTimes(
                    soft("oneDay"), List.of("T1"), List.of("Mon"), 0, 1),
                new XhsttConstraint.LimitBusyTimes(
                    soft("atLeast"), List.of("T1"), List.of("Mon", "Tue"), 1, 2)));

    assertThat(imported.dropped())
        .extracting(XhsttImport.Dropped::constraint, XhsttImport.Dropped::points)
        .containsExactly(
            tuple("onClass", 1), tuple("someTimes", 1), tuple("oneDay", 1), tuple("atLeast", 1));
    assertThat(imported.problem().teacher("T1").orElseThrow().limits())
        .containsExactly(TeacherLimit.soft(TeacherLimit.Kind.DAYS, 1, 5));
  }

  @Test
  void mapsARequiredMaximumOfDaysToAHardLimitWhateverItsWeight() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(), maxDays(new XhsttConstraint.Header("cluster", true, 100), 1, "T1")));

    assertThat(imported.problem().teacher("T1").orElseThrow().limits())
        .containsExactly(TeacherLimit.hard(TeacherLimit.Kind.DAYS, 1));
    assertThat(imported.dropped()).isEmpty();
  }

  @Test
  void dropsABusyTimeLimitThatRepeatsATimeGroup() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                plainEvents(),
                new XhsttConstraint.ClusterBusyTimes(
                    soft("twice"), List.of("T1"), List.of("Mon", "Tue", "Tue"), 0, 1)));

    assertThat(imported.dropped())
        .extracting(XhsttImport.Dropped::constraint, XhsttImport.Dropped::points)
        .containsExactly(tuple("twice", 1));
    assertThat(imported.problem().teacher("T1").orElseThrow().limits()).isEmpty();
  }

  @Test
  void neitherMapsNorDropsARequiredLimitOfWeightZero() {
    XhsttImport imported =
        XhsttImport.of(
            instance(plainEvents(), maxDays(new XhsttConstraint.Header("free", true, 0), 0, "T1")));

    assertThat(imported.problem().teacher("T1").orElseThrow().limits()).isEmpty();
    assertThat(imported.dropped()).isEmpty();
  }

  @Test
  void scoresEachBusyTimeLimitAsTheEvaluatorDoes() {
    XhsttInstance instance =
        instance(
            plainEvents(),
            maxDays(new XhsttConstraint.Header("cluster", false, 7), 1, "T1"),
            maxPerDay(new XhsttConstraint.Header("limit", false, 3), 1, "T1"));
    XhsttImport imported = XhsttImport.of(instance);
    // T1 is busy twice on Monday and once on Tuesday.
    Timetable timetable =
        new Timetable(
            List.of(
                new Assignment(new SessionId("A", 0), new Slot(0, 0), Optional.empty()),
                new Assignment(new SessionId("A", 1), new Slot(0, 1), Optional.empty()),
                new Assignment(new SessionId("B", 0), new Slot(1, 0), Optional.empty())));
    SoftScore score = TimetableVerifier.verify(imported.problem(), timetable).softScore();

    XhsttCost cost = XhsttEvaluator.evaluate(instance, imported.solution(timetable));

    assertThat(cost.constraints())
        .filteredOn(c -> c.id().equals("cluster") || c.id().equals("limit"))
        .extracting(XhsttCost.ConstraintCost::cost)
        .containsExactly(
            score.total(SoftConstraint.TEACHER_MAX_DAYS),
            score.total(SoftConstraint.TEACHER_MAX_PERIODS))
        .containsExactly(7L, 3L);
  }

  private static List<XhsttInstance.Event> twoRoomEvents() {
    return List.of(
        event("A", 2, pre("C1"), pre("T1"), open("Pista"), open("Gym")),
        event("B", 1, pre("C2"), pre("T2"), open("Pista"), open("Gym")));
  }

  private static XhsttConstraint[] roomConstraints() {
    return new XhsttConstraint[] {
      new XhsttConstraint.AssignResource(hard("gym"), ALL, "Gym"),
      new XhsttConstraint.AssignResource(hard("pista"), ALL, "Pista"),
      new XhsttConstraint.PreferResources(hard("gyms"), ALL, Set.of("G1", "G2"), "Gym"),
      new XhsttConstraint.PreferResources(hard("pistas"), ALL, Set.of("P1"), "Pista"),
      new XhsttConstraint.PreferResources(soft("first"), ALL, Set.of("G1"), "Gym"),
      unavailable(hard("closed"), "P1", "Mon1")
    };
  }

  @Test
  void requiresARoomForEveryOpenRole() {
    XhsttImport imported = XhsttImport.of(instance(twoRoomEvents(), roomConstraints()));

    assertThat(imported.problem().rooms())
        .extracting(Room::id, Room::type)
        .containsExactly(tuple("P1", "Pista"), tuple("G1", "Gym"), tuple("G2", "Gym"));
    assertThat(imported.problem().lessons())
        .filteredOn(lesson -> ALL.contains(lesson.id()))
        .extracting(Lesson::roomTypes)
        .containsExactly(List.of("Pista", "Gym"), List.of("Pista", "Gym"));
    assertThat(imported.dropped())
        .extracting(XhsttImport.Dropped::constraint, XhsttImport.Dropped::points)
        .containsExactly(tuple("first", 2));
  }

  @Test
  void dropsASoftAssignResourceAndLeavesItsRoleUnassigned() {
    XhsttInstance instance =
        instance(
            List.of(event("A", 2, pre("C1"), pre("T1"), open("Pista"), open("Gym"))),
            new XhsttConstraint.AssignResource(hard("gym"), List.of("A"), "Gym"),
            new XhsttConstraint.AssignResource(soft("pista"), List.of("A"), "Pista"),
            new XhsttConstraint.PreferResources(hard("gyms"), List.of("A"), Set.of("G1"), "Gym"),
            new XhsttConstraint.PreferResources(
                hard("pistas"), List.of("A"), Set.of("P1"), "Pista"));

    XhsttImport imported = XhsttImport.of(instance);

    assertThat(imported.dropped())
        .containsExactly(new XhsttImport.Dropped("pista", "AssignResourceConstraint", false, 5, 1));
    assertThat(imported.problem().lesson("A").orElseThrow().roomTypes()).containsExactly("Gym");
    assertThat(imported.problem().rooms()).extracting(Room::id).containsExactly("G1");
    Timetable timetable =
        new Timetable(List.of(atRooms("A", 0, 0, 0, "G1"), atRooms("A", 1, 1, 0, "G1")));
    XhsttSolution solution = imported.solution(timetable);
    assertThat(solution.events())
        .extracting(XhsttSolution.SolutionEvent::resources)
        .containsExactly(Map.of("Gym", "G1"), Map.of("Gym", "G1"));
    // The evaluator still charges the soft constraint for what stays unassigned.
    assertThat(XhsttEvaluator.evaluate(instance, solution).objective()).isEqualTo(10);
  }

  @Test
  void requiresARoomForARoleWithAHardAndASoftAssignResource() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                List.of(event("A", 1, pre("C1"), pre("T1"), open("Gym"))),
                new XhsttConstraint.AssignResource(soft("wish"), List.of("A"), "Gym"),
                new XhsttConstraint.AssignResource(hard("gym"), List.of("A"), "Gym")));

    assertThat(imported.problem().lesson("A").orElseThrow().roomTypes()).containsExactly("Gym");
    assertThat(imported.dropped())
        .containsExactly(new XhsttImport.Dropped("wish", "AssignResourceConstraint", false, 5, 1));
  }

  @Test
  void closesAnUnavailableRoomWithAPinnedLesson() {
    XhsttImport imported = XhsttImport.of(instance(twoRoomEvents(), roomConstraints()));

    Lesson closure = imported.problem().lesson("closed~P1~Mon1").orElseThrow();
    assertThat(closure.roomTypes()).containsExactly("Pista");
    assertThat(imported.problem().pins())
        .containsExactly(
            new Pin(new SessionId(closure.id(), 0), new Slot(0, 0), Optional.of("P1")));
  }

  @Test
  void givesAnEventOneRoleForEveryRoomItPreassigns() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                List.of(
                    event("A", 1, pre("C1"), pre("T1"), pre("G2"), pre("P1")),
                    event("B", 1, pre("C2"), pre("T2"), open("Gym"))),
                new XhsttConstraint.PreferResources(hard("gyms"), ALL, Set.of("G1", "G2"), "Gym"),
                unavailable(hard("closed"), "P1", "Mon1")));

    Problem problem = imported.problem();
    // P1 is only ever preassigned, so it clashes and closes as a Teacher does.
    assertThat(problem.teachers())
        .extracting(Teacher::id, Teacher::unavailable)
        .contains(tuple("P1", Set.of(new Slot(0, 0))));
    assertThat(problem.lesson("A").orElseThrow().teacherIds()).containsExactly("T1", "P1");
    assertThat(problem.lesson("A").orElseThrow().roomTypes()).containsExactly("Gym");
    assertThat(problem.blocks()).isEmpty();
    // A may take G1 and leave G2 to another event, so G2 cannot count as expressed.
    assertThat(imported.dropped())
        .containsExactly(new XhsttImport.Dropped("clashes", "AvoidClashesConstraint", true, 1, 1));
  }

  @Test
  void holdsEveryRoomOfATypeWithoutDroppingAnything() {
    XhsttImport imported =
        XhsttImport.of(
            instance(
                List.of(
                    event("A", 1, pre("C1"), pre("T1"), pre("G1"), pre("G2")),
                    event("B", 1, pre("C2"), pre("T2"), open("Gym"))),
                new XhsttConstraint.PreferResources(hard("gyms"), ALL, Set.of("G1", "G2"), "Gym")));

    assertThat(imported.problem().lesson("A").orElseThrow().roomTypes())
        .containsExactly("Gym", "Gym");
    assertThat(imported.problem().lessons()).hasSize(2);
    assertThat(imported.dropped()).isEmpty();
  }

  @Test
  void scoresOurTimetableThroughTheEvaluator() {
    XhsttInstance instance = instance(twoRoomEvents(), roomConstraints());
    XhsttImport imported = XhsttImport.of(instance);
    Timetable timetable =
        new Timetable(
            List.of(
                atRooms("A", 0, 0, 1, "P1", "G1"),
                atRooms("A", 1, 1, 0, "P1", "G1"),
                atRooms("B", 0, 1, 1, "P1", "G2"),
                atRooms("closed~P1~Mon1", 0, 0, 0, "P1")));
    assertThat(TimetableVerifier.verify(imported.problem(), timetable).violations()).isEmpty();

    XhsttSolution solution = imported.solution(timetable);

    assertThat(solution.events())
        .containsExactly(
            new XhsttSolution.SolutionEvent("A", 1, "Mon2", Map.of("Pista", "P1", "Gym", "G1")),
            new XhsttSolution.SolutionEvent("A", 1, "Tue1", Map.of("Pista", "P1", "Gym", "G1")),
            new XhsttSolution.SolutionEvent("B", 1, "Tue2", Map.of("Pista", "P1", "Gym", "G2")));
    assertThat(XhsttEvaluator.evaluate(instance, solution).infeasibility()).isZero();
  }

  @Test
  void rejectsShapesItCannotMapInsteadOfIgnoringThem() {
    XhsttInstance overlapping =
        instance(
            List.of(
                event("A", 1, pre("C1"), pre("T1"), open("Gym")),
                event("B", 1, pre("C2"), pre("T2"), open("Pista"))),
            new XhsttConstraint.PreferResources(hard("g"), ALL, Set.of("G1", "P1"), "Gym"),
            new XhsttConstraint.PreferResources(hard("p"), ALL, Set.of("P1"), "Pista"));
    XhsttInstance base = instance(plainEvents());
    XhsttInstance clashing =
        new XhsttInstance(
            base.id(),
            base.times(),
            base.timeGroups(),
            base.days(),
            base.resources(),
            base.events(),
            base.eventGroups(),
            List.of());

    assertThatThrownBy(() -> XhsttImport.of(overlapping))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessageContaining("Gym");
    assertThatThrownBy(() -> XhsttImport.of(clashing))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessageContaining("AvoidClashes");
  }

  private static Assignment atRooms(
      String lesson, int index, int day, int period, String... rooms) {
    return new Assignment(new SessionId(lesson, index), new Slot(day, period), List.of(rooms));
  }
}
