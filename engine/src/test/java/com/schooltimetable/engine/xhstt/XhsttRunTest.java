package com.schooltimetable.engine.xhstt;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.model.UndesiredSet;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.SoftPenalty;
import com.schooltimetable.engine.verifier.SoftScore;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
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
      // last-hour reaches 0 only if CP-SAT proves optimality within the limit.
      assertThat(costs.get().status()).isEqualTo(SolveStatus.OPTIMAL);
      assertThat(lastHourCost(costs.get().withoutPostSolve())).isZero();
    }
  }

  private static void assertMapping(XhsttInstance instance, XhsttImport imported) {
    assertThat(imported.problem().lessons()).hasSize(227);
    assertThat(imported.problem().sessions()).hasSize(443);
    assertThat(imported.problem().teachers()).hasSize(70);
    assertThat(imported.problem().studentSets()).hasSize(22);
    assertThat(imported.problem().rooms()).extracting(Room::id).containsExactly("GIM1", "GIM2");
    // The hard SpreadEvents is S2: the only weight set, and not among the dropped.
    assertThat(imported.problem().studentSets())
        .filteredOn(group -> !group.undesiredSets().isEmpty())
        .hasSize(20)
        .allSatisfy(group ->
            assertThat(group.undesiredSets())
                .extracting(UndesiredSet::weight)
                .containsExactly(100));
    assertThat(imported.problem().weights())
        .isEqualTo(new SoftWeights(0, XhsttImport.SPREAD_WEIGHT, 0, 0));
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
            tuple("SpreadEvents_links", "SpreadEventsConstraint", false, 75),
            tuple("SpreadEvents_MWF_100", "SpreadEventsConstraint", false, 12),
            tuple("SpreadEvents_MWF_95", "SpreadEventsConstraint", false, 45),
            tuple("SpreadEvents_TWT_100", "SpreadEventsConstraint", false, 4),
            tuple("SpreadEvents_TWT_95", "SpreadEventsConstraint", false, 2),
            tuple("SpreadEvents_95_2", "SpreadEventsConstraint", false, 49),
            tuple("SpreadEvents_50_3", "SpreadEventsConstraint", false, 4),
            tuple("SpreadEvents_80_3", "SpreadEventsConstraint", false, 2),
            tuple("SpreadEvents_100_3", "SpreadEventsConstraint", false, 70));
    assertThat(imported.dropped().stream().mapToInt(XhsttImport.Dropped::points).sum())
        .isEqualTo(297);
    // The six ClusterBusyTimes and the LimitBusyTimes are Teacher limits of weight 100.
    assertThat(imported.problem().teachers())
        .flatExtracting(Teacher::limits)
        .hasSize(6 + 66)
        .allSatisfy(limit -> assertThat(limit.weight()).hasValue(100));
  }

  private static long lastHourCost(XhsttCost cost) {
    return cost.constraints().stream()
        .filter(c -> c.id().equals("AvoidUnavailableTimes_last-hour"))
        .mapToLong(c -> c.cost())
        .sum();
  }

  /** Each Teacher limit term of our score is the XHSTT cost of the constraint it maps. */
  private static void assertLimitCosts(XhsttInstance instance, XhsttCost cost, SoftScore score) {
    int mapped = 0;
    for (XhsttConstraint constraint : instance.constraints()) {
      SoftConstraint term;
      List<String> resources;
      if (constraint instanceof XhsttConstraint.ClusterBusyTimes c) {
        term = SoftConstraint.TEACHER_MAX_DAYS;
        resources = c.resources();
      } else if (constraint instanceof XhsttConstraint.LimitBusyTimes c) {
        term = SoftConstraint.TEACHER_MAX_PERIODS;
        resources = c.resources();
      } else {
        continue;
      }
      long ours =
          score.penalties().stream()
              .filter(p -> p.constraint() == term && resources.contains(p.entityId()))
              .mapToLong(SoftPenalty::cost)
              .sum();
      assertThat(cost.constraints())
          .filteredOn(c -> c.id().equals(constraint.header().id()))
          .extracting(XhsttCost.ConstraintCost::cost)
          .containsExactly(ours);
      mapped++;
    }
    assertThat(mapped).isEqualTo(7);
  }

  private record Costs(SolveStatus status, XhsttCost withoutPostSolve, XhsttCost withPostSolve) {}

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
    assertLimitCosts(instance, withoutPostSolve, report.softScore());
    XhsttSolution completed = imported.assignDroppedRoles(solution);
    XhsttCost withPostSolve = XhsttEvaluator.evaluate(instance, completed);
    print("with post-solve", withPostSolve);
    completed.events().stream()
        .filter(part -> isOpen(instance, part))
        .forEach(part -> System.out.printf("  left open: %s at %s%n", part.event(), part.time()));
    return Optional.of(new Costs(result.status(), withoutPostSolve, withPostSolve));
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
