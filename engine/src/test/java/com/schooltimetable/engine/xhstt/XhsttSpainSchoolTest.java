package com.schooltimetable.engine.xhstt;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Against the published instance and its solutions; {@code ./gradlew :engine:xhsttTest}. */
@Tag("xhstt")
class XhsttSpainSchoolTest {

  private static XhsttArchive archive;

  @BeforeAll
  static void read() throws IOException {
    try (InputStream in = Files.newInputStream(Path.of(System.getProperty("xhstt.spainSchool")))) {
      archive = XhsttReader.read(in);
    }
  }

  @Test
  void readsTheWholeInstance() {
    XhsttInstance instance = archive.instances().getFirst();

    assertThat(instance.times()).hasSize(35);
    assertThat(instance.days()).hasSize(5);
    assertThat(instance.resources().values())
        .extracting(XhsttInstance.Resource::type)
        .filteredOn("Teacher"::equals)
        .hasSize(66);
    assertThat(instance.events()).hasSize(225);
    assertThat(instance.events().values())
        .extracting(XhsttInstance.Event::duration)
        .satisfies(
            durations -> assertThat(durations.stream().mapToInt(d -> d).sum()).isEqualTo(439));
    assertThat(instance.constraints()).hasSize(79);
    assertThat(instance.constraints()).filteredOn(c -> c.header().required()).hasSize(62);
  }

  @Test
  void costsEachSpreadEventsAsTheEvaluatorDoes() {
    XhsttInstance instance = archive.instances().getFirst();
    XhsttImport imported = XhsttImport.of(instance);

    XhsttSpreadCostTest.Compared compared =
        XhsttSpreadCostTest.assertSameSpreadCosts(
            instance,
            imported,
            XhsttSpreadCostTest.anyTimetable(imported.problem(), new Random(5)));

    assertThat(compared.soft()).isPositive();
    assertThat(compared.hard()).isPositive();
  }

  /** A random timetable with a crowded Monday, as a solved one costs 0 on these constraints. */
  @Test
  void scoresEachTeacherLimitOfAPerturbedTimetableAsTheEvaluatorDoes() {
    XhsttInstance instance = archive.instances().getFirst();
    XhsttImport imported = XhsttImport.of(instance);
    Random random = new Random(1);
    int periods = imported.problem().timeGrid().periodCount();
    Timetable timetable =
        new Timetable(
            imported.problem().sessions().stream()
                .map(session ->
                    new Assignment(
                        session.id(),
                        new Slot(
                            random.nextInt(3) == 0
                                ? 0
                                : random.nextInt(imported.problem().timeGrid().dayCount()),
                            random.nextInt(periods - session.length() + 1)),
                        session.lesson().roomTypes().stream()
                            .map(type -> firstRoom(imported.problem(), type))
                            .toList()))
                .toList());

    XhsttCost cost = XhsttEvaluator.evaluate(instance, imported.solution(timetable));

    for (String type : List.of("ClusterBusyTimesConstraint", "LimitBusyTimesConstraint")) {
      assertThat(
              cost.constraints().stream()
                  .filter(c -> c.type().equals(type))
                  .mapToLong(XhsttCost.ConstraintCost::cost)
                  .sum())
          .as(type)
          .isPositive();
    }
    XhsttRunTest.assertLimitCosts(
        instance, cost, TimetableVerifier.verify(imported.problem(), timetable).softScore());
  }

  @Test
  void theClosingLessonsHoldTheUnavailableRoomsAndStayOutOfTheSolution() {
    XhsttInstance instance = archive.instances().getFirst();
    XhsttImport imported = XhsttImport.of(instance);
    Problem problem = imported.problem();

    Set<String> unavailable = new TreeSet<>();
    for (XhsttConstraint constraint : instance.constraints()) {
      if (constraint instanceof XhsttConstraint.AvoidUnavailableTimes c && c.header().required()) {
        c.resources().stream()
            .filter(r -> problem.room(r).isPresent())
            .forEach(r -> c.times().forEach(time -> unavailable.add(r + " " + time)));
      }
    }
    int periods = problem.timeGrid().periodCount();
    // The closing Lessons are in no spread rule, so they cost nothing.
    assertThat(problem.spreadRules())
        .flatExtracting(SpreadRule::lessonIds)
        .doesNotContainAnyElementsOf(
            problem.pins().stream().map(pin -> pin.session().lessonId()).toList());
    assertThat(unavailable).isNotEmpty();
    assertThat(problem.pins())
        .extracting(pin ->
            pin.roomId().orElseThrow()
                + " "
                + instance.times().get(pin.start().day() * periods + pin.start().period()))
        .containsExactlyInAnyOrderElementsOf(unavailable);

    SolveResult result = new CpSatSolver().solve(problem, new SolveOptions(Duration.ofSeconds(60)));
    XhsttSolution solution = imported.solution(result.timetable().orElseThrow());

    assertThat(solution.events())
        .extracting(XhsttSolution.SolutionEvent::event)
        .allMatch(instance.events()::containsKey);
    assertThat(XhsttEvaluator.evaluate(instance, solution).infeasibility()).isZero();
  }

  /** 15 s is the greedy share of a 60 s CP-SAT solve. */
  @Test
  void greedyAloneReturnsACompleteFeasibleTimetable() {
    XhsttInstance instance = archive.instances().getFirst();
    XhsttImport imported = XhsttImport.of(instance);
    Problem problem = imported.problem();

    SolveResult result =
        new GreedySolver().solve(problem, new SolveOptions(Duration.ofSeconds(15)));

    System.out.printf("greedy: %s in %d ms%n", result.status(), result.elapsed().toMillis());
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    Timetable timetable = result.timetable().orElseThrow();
    assertThat(timetable.assignments()).hasSameSizeAs(problem.sessions());
    assertThat(TimetableVerifier.verify(problem, timetable).violations()).isEmpty();
    XhsttCost cost = XhsttEvaluator.evaluate(instance, imported.solution(timetable));
    System.out.printf("greedy: %d / %d%n", cost.infeasibility(), cost.objective());
    assertThat(cost.infeasibility()).isZero();
  }

  private static String firstRoom(Problem problem, String type) {
    return problem.rooms().stream()
        .filter(room -> room.type().equals(type))
        .findFirst()
        .orElseThrow()
        .id();
  }

  @ParameterizedTest(name = "{0}: {1} / {2}")
  @CsvSource({
    "FET5.16.0_2012-03-09,                 3, 5966",
    "LectioIntegerProgramming,             0,  357",
    "LectioIntegerProgramming_2014-08-27,  0,  336",
    "LectioIntegerProgramming_2016-01-04,  0,  335",
    "Dudek Timetables 2026,                0,  335",
  })
  void reproducesThePublishedCost(String group, long infeasibility, long objective) {
    XhsttSolution solution =
        archive.solutionGroups().stream()
            .filter(g -> g.id().equals(group))
            .findFirst()
            .orElseThrow()
            .solutions()
            .getFirst();

    XhsttCost cost = XhsttEvaluator.evaluate(archive.instances().getFirst(), solution);

    System.out.printf("%s: %d / %d%n", group, cost.infeasibility(), cost.objective());
    cost.constraints().stream()
        .filter(c -> c.cost() > 0)
        .forEach(c ->
            System.out.printf(
                "  %-4s %-32s %-40s deviation %d cost %d%n",
                c.required() ? "hard" : "soft", c.type(), c.id(), c.deviation(), c.cost()));
    assertThat(cost.infeasibility()).isEqualTo(infeasibility);
    assertThat(cost.objective()).isEqualTo(objective);
  }
}
