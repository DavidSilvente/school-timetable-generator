package com.schooltimetable.engine.xhstt;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.verifier.SoftPenalty;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Every SpreadEvents costs our spread rules what it costs XhsttEvaluator. */
class XhsttSpreadCostTest {

  /** Per constraint of the instance, the comparisons that had a cost. */
  record Compared(int soft, int hard) {}

  /** Compares each mapped SpreadEvents on one timetable of the imported Problem. */
  static Compared assertSameSpreadCosts(
      XhsttInstance instance, XhsttImport imported, Timetable timetable) {
    VerificationReport report = TimetableVerifier.verify(imported.problem(), timetable);
    Map<String, Long> costs =
        XhsttEvaluator.evaluate(instance, imported.solution(timetable)).constraints().stream()
            .collect(Collectors.toMap(c -> c.id(), c -> c.cost()));
    Set<String> dropped =
        imported.dropped().stream()
            .map(XhsttImport.Dropped::constraint)
            .collect(Collectors.toSet());
    int soft = 0;
    int hard = 0;
    for (XhsttConstraint constraint : instance.constraints()) {
      if (!(constraint instanceof XhsttConstraint.SpreadEvents spread)) {
        continue;
      }
      String id = spread.header().id();
      Set<String> rules =
          spread.eventGroups().stream().map(group -> id + "/" + group).collect(Collectors.toSet());
      long ours =
          report.softScore().penalties().stream()
              .filter(p -> rules.contains(p.entityId()))
              .mapToLong(SoftPenalty::cost)
              .sum();
      boolean violated =
          report.violations().stream()
              .anyMatch(v -> v.resourceIds().stream().anyMatch(rules::contains));
      long theirs = costs.get(id);
      boolean mappedHard = spread.header().required() && !dropped.contains(id);
      boolean mappedSoft = !spread.header().required() && !dropped.contains(id);
      assertThat(ours).as(id).isEqualTo(mappedSoft ? theirs : 0);
      assertThat(violated).as(id).isEqualTo(mappedHard && theirs > 0);
      soft += ours > 0 ? 1 : 0;
      hard += violated ? 1 : 0;
    }
    return new Compared(soft, hard);
  }

  /** A seeded timetable that only keeps every Session inside its Day. */
  static Timetable anyTimetable(Problem problem, Random random) {
    List<Assignment> assignments = new ArrayList<>();
    for (Session session : problem.sessions()) {
      Slot start =
          new Slot(
              random.nextInt(problem.timeGrid().dayCount()),
              random.nextInt(problem.timeGrid().periodCount() - session.length() + 1));
      List<String> rooms =
          session.lesson().roomTypes().stream()
              .map(type ->
                  problem.rooms().stream()
                      .filter(room -> room.type().equals(type))
                      .findFirst()
                      .orElseThrow()
                      .id())
              .toList();
      assignments.add(new Assignment(session.id(), start, rooms));
    }
    return new Timetable(assignments);
  }

  @Test
  void costsEachSpreadEventsAsTheEvaluatorDoesOnRandomTinyInstances() {
    Random random = new Random(5);
    int soft = 0;
    int hard = 0;
    for (int i = 0; i < 200; i++) {
      XhsttInstance instance = instance(random);
      XhsttImport imported = XhsttImport.of(instance);
      for (int t = 0; t < 10; t++) {
        Compared compared =
            assertSameSpreadCosts(instance, imported, anyTimetable(imported.problem(), random));
        soft += compared.soft();
        hard += compared.hard();
      }
    }
    assertThat(soft).isGreaterThan(100);
    assertThat(hard).isGreaterThan(100);
  }

  private static XhsttInstance.EventResource preassigned(String resource) {
    return new XhsttInstance.EventResource(resource, null, null);
  }

  /**
   * Two events of one time each and 1 to 3 SpreadEvents: groups may repeat, weights may be 0, and
   * the "firsts" time group, not being whole Days, gets its constraint dropped.
   */
  private static XhsttInstance instance(Random random) {
    Map<String, XhsttInstance.Resource> resources = new LinkedHashMap<>();
    Map<String, XhsttInstance.Event> events = new LinkedHashMap<>();
    for (String id : List.of("A", "B")) {
      resources.put("C" + id, new XhsttInstance.Resource("C" + id, "Class"));
      resources.put("T" + id, new XhsttInstance.Resource("T" + id, "Teacher"));
      events.put(
          id,
          new XhsttInstance.Event(
              id, id.equals("A") ? 2 : 1, List.of(preassigned("C" + id), preassigned("T" + id))));
    }
    Map<String, List<String>> timeGroups =
        Map.of(
            "Mon", List.of("Mon1", "Mon2"),
            "Tue", List.of("Tue1", "Tue2"),
            "both", List.of("Mon1", "Mon2", "Tue1", "Tue2"),
            "firsts", List.of("Mon1", "Tue1"));
    List<String> limited = List.of("Mon", "Tue", "both", "firsts");
    List<String> grouped = List.of("A", "B", "both");
    List<XhsttConstraint> constraints = new ArrayList<>();
    constraints.add(
        new XhsttConstraint.AvoidClashes(
            new XhsttConstraint.Header("clashes", true, 1), List.copyOf(resources.keySet())));
    int spreads = 1 + random.nextInt(3);
    for (int k = 0; k < spreads; k++) {
      List<XhsttConstraint.SpreadLimit> limits = new ArrayList<>();
      for (int l = random.nextInt(3); l >= 0; l--) {
        limits.add(
            new XhsttConstraint.SpreadLimit(
                limited.get(random.nextInt(8) == 0 ? 3 : random.nextInt(3)),
                random.nextInt(3),
                random.nextInt(4)));
      }
      List<String> groups = new ArrayList<>();
      for (int g = random.nextInt(3); g >= 0; g--) {
        groups.add(grouped.get(random.nextInt(3)));
      }
      int weight = random.nextInt(5) == 0 ? 0 : 1 + random.nextInt(50);
      constraints.add(
          new XhsttConstraint.SpreadEvents(
              new XhsttConstraint.Header("c" + k, random.nextInt(4) == 0, weight), groups, limits));
    }
    return new XhsttInstance(
        "tiny",
        List.of("Mon1", "Mon2", "Tue1", "Tue2"),
        timeGroups,
        List.of("Mon", "Tue"),
        resources,
        events,
        Map.of("A", List.of("A"), "B", List.of("B"), "both", List.of("A", "B")),
        constraints);
  }
}
