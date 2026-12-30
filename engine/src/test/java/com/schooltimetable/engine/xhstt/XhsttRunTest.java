package com.schooltimetable.engine.xhstt;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.model.UndesiredSet;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.SoftPenalty;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Solves SpainSchool, pins its deterministic figures and prints its XHSTT cost; {@code ./gradlew
 * :engine:xhsttRun}.
 */
@Tag("xhsttRun")
class XhsttRunTest {

  private static final SolveOptions LIMIT = new SolveOptions(Duration.ofSeconds(60));

  @Test
  void solvesSpainSchool() throws IOException, InterruptedException {
    XhsttInstance instance;
    try (InputStream in = Files.newInputStream(Path.of(System.getProperty("xhstt.spainSchool")))) {
      instance = XhsttReader.read(in).instances().getFirst();
    }
    XhsttImport imported = XhsttImport.of(instance);
    System.out.printf(
        "Lessons %d, Sessions %d, Teachers %d, Class groups %d, Rooms %d, weights %s%n",
        imported.problem().lessons().size(),
        imported.problem().sessions().size(),
        imported.problem().teachers().size(),
        imported.problem().studentSets().size(),
        imported.problem().rooms().size(),
        imported.problem().weights());
    imported.dropped().forEach(d -> System.out.println("dropped " + d));
    assertMapping(instance, imported);

    run("greedy", new GreedySolver(), instance, imported);
    for (int i = 1; i <= 3; i++) {
      Optional<Costs> costs = run("CP-SAT run " + i, new CpSatSolver(), instance, imported);
      // 33 is the duration of the events whose PISTA is left open. How many the post-solve fills
      // depends on the times of the solution found, as the PISTA role is not in the model.
      assertThat(costs).isPresent();
      assertThat(costs.get().withoutPostSolve().infeasibility()).isEqualTo(33);
      assertThat(costs.get().withPostSolve().infeasibility()).isLessThan(33);
    }
  }

  private static void assertMapping(XhsttInstance instance, XhsttImport imported) {
    assertThat(imported.problem().lessons()).hasSize(227);
    assertThat(imported.problem().sessions()).hasSize(443);
    assertThat(imported.problem().teachers()).hasSize(70);
    assertThat(imported.problem().studentSets()).hasSize(22);
    assertThat(imported.problem().rooms()).extracting(Room::id).containsExactly("GIM1", "GIM2");
    // Every SpreadEvents is a spread rule per event group, none among the dropped.
    assertThat(imported.problem().studentSets())
        .filteredOn(group -> !group.undesiredSets().isEmpty())
        .hasSize(20)
        .allSatisfy(group ->
            assertThat(group.undesiredSets())
                .extracting(UndesiredSet::weight)
                .containsExactly(100));
    assertThat(imported.problem().weights()).isEqualTo(SoftWeights.NONE);
    assertThat(imported.problem().spreadRules()).hasSize(408);
    assertThat(imported.problem().spreadRules())
        .filteredOn(SpreadRule::isHard)
        .hasSize(145)
        .allSatisfy(rule -> assertThat(rule.id()).startsWith("SpreadEvents_courses/"));
    assertThat(instance.constraints()).hasSize(79);
    assertThat(imported.dropped())
        .extracting(
            XhsttImport.Dropped::constraint,
            XhsttImport.Dropped::type,
            XhsttImport.Dropped::required,
            XhsttImport.Dropped::points)
        .containsExactly(
            tuple("AssignResources_PISTA", "AssignResourceConstraint", true, 17),
            tuple("PreferredResourcesPISTA", "PreferResourcesConstraint", true, 17),
            tuple("ClusterBusyTimes_303", "ClusterBusyTimesConstraint", false, 1),
            tuple("ClusterBusyTimes_304", "ClusterBusyTimesConstraint", false, 1),
            tuple("ClusterBusyTimes_305", "ClusterBusyTimesConstraint", false, 1),
            tuple("ClusterBusyTimes_306", "ClusterBusyTimesConstraint", false, 1),
            tuple("ClusterBusyTimes_307", "ClusterBusyTimesConstraint", false, 1),
            tuple("ClusterBusyTimes_308", "ClusterBusyTimesConstraint", false, 1),
            tuple("LimitBusyTimes_310", "LimitBusyTimesConstraint", false, 66));
    assertThat(imported.dropped().stream().mapToInt(XhsttImport.Dropped::points).sum())
        .isEqualTo(106);
  }

  private static long lastHourCost(XhsttCost cost) {
    return cost.constraints().stream()
        .filter(c -> c.id().equals("AvoidUnavailableTimes_last-hour"))
        .mapToLong(c -> c.cost())
        .sum();
  }

  private record Costs(XhsttCost withoutPostSolve, XhsttCost withPostSolve) {}

  private static Optional<Costs> run(
      String name, Solver solver, XhsttInstance instance, XhsttImport imported)
      throws IOException, InterruptedException {
    System.out.printf("%n== %s%nuptime before: %s%n", name, uptime());
    SolveResult result = solver.solve(imported.problem(), LIMIT);
    System.out.printf(
        "uptime after:  %s%nstatus %s in %.1f s%n",
        uptime(), result.status(), result.elapsed().toMillis() / 1000.0);
    if (result.timetable().isEmpty()) {
      return Optional.empty();
    }
    Timetable timetable = result.timetable().get();
    VerificationReport report = TimetableVerifier.verify(imported.problem(), timetable);
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective().getAsLong()).isEqualTo(report.softScore().total());
    System.out.println("our objective " + report.softScore().total());
    XhsttSolution solution = imported.solution(timetable);
    XhsttCost withoutPostSolve = XhsttEvaluator.evaluate(instance, solution);
    print("without post-solve", withoutPostSolve);
    // last-hour is the only Undesired slots of the instance, so S3 is its XHSTT cost.
    assertThat(lastHourCost(withoutPostSolve))
        .isEqualTo(report.softScore().total(SoftConstraint.UNDESIRED_SLOTS));
    for (XhsttCost.ConstraintCost spread : withoutPostSolve.constraints()) {
      if (spread.type().equals("SpreadEventsConstraint")) {
        Set<String> rules = spreadRuleIds(instance, spread.id());
        // Ours is 0 for the hard one, which the Verifier reports as a violation instead.
        assertThat(
                report.softScore().penalties().stream()
                    .filter(p -> rules.contains(p.entityId()))
                    .mapToLong(SoftPenalty::cost)
                    .sum())
            .as(spread.id())
            .isEqualTo(spread.cost());
      }
    }
    XhsttSolution completed = imported.assignDroppedRoles(solution);
    XhsttCost withPostSolve = XhsttEvaluator.evaluate(instance, completed);
    print("with post-solve", withPostSolve);
    completed.events().stream()
        .filter(part -> isOpen(instance, part))
        .forEach(part -> System.out.printf("  left open: %s at %s%n", part.event(), part.time()));
    return Optional.of(new Costs(withoutPostSolve, withPostSolve));
  }

  /** One per event group of the SpreadEvents, as XhsttImport names them. */
  private static Set<String> spreadRuleIds(XhsttInstance instance, String constraint) {
    return instance.constraints().stream()
        .filter(c -> c.header().id().equals(constraint))
        .flatMap(c -> ((XhsttConstraint.SpreadEvents) c).eventGroups().stream())
        .map(group -> constraint + "/" + group)
        .collect(Collectors.toSet());
  }

  private static boolean isOpen(XhsttInstance instance, XhsttSolution.SolutionEvent part) {
    long roles =
        instance.events().get(part.event()).resources().stream()
            .filter(slot -> slot.resource() == null)
            .count();
    return part.resources().size() < roles;
  }

  private static void print(String label, XhsttCost cost) {
    System.out.printf(
        "%s: infeasibility %d, objective %d%n", label, cost.infeasibility(), cost.objective());
    cost.constraints().stream()
        .filter(c -> c.cost() > 0)
        .forEach(c ->
            System.out.printf(
                "  %-4s %-32s %-40s deviation %d cost %d%n",
                c.required() ? "hard" : "soft", c.type(), c.id(), c.deviation(), c.cost()));
  }

  private static String uptime() throws IOException, InterruptedException {
    Process process = new ProcessBuilder("uptime").start();
    String output = new String(process.getInputStream().readAllBytes(), UTF_8).strip();
    process.waitFor();
    return output;
  }
}
