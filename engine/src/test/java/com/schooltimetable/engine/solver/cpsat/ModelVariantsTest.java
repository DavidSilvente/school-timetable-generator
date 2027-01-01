package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.atRooms;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpModelProto;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverSolutionCallback;
import com.google.ortools.sat.CpSolverStatus;
import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The {@link ModelVariant}s change how CP-SAT searches, never the optimum: the same status and
 * objective as the production model, on timetables the Verifier accepts with that score.
 */
class ModelVariantsTest {

  static {
    Loader.loadNativeLibraries();
  }

  private static final int CASES = 20;
  private static final int TINY_CASES = 60;
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(30));
  private static final SolveOptions CHANGES_FIRST = new SolveOptions(Duration.ofSeconds(30), true);

  @Test
  void everyVariantFindsTheOptimumOfTheProductionModel() {
    Set<SolveStatus> statuses = EnumSet.noneOf(SolveStatus.class);
    for (long seed = 0; seed < CASES; seed++) {
      Problem repeated = repeatedSessions(new Random(seed));
      statuses.add(agree(repeated, OPTIONS, "repeated, seed " + seed));
      agree(repeated, CHANGES_FIRST, "changes first, seed " + seed);
      statuses.add(
          agree(
              CpSatSolverPropertyTest.randomMultiRoleProblem(new Random(seed)),
              OPTIONS,
              "multi-role, seed " + seed));
    }
    for (long seed = 0; seed < TINY_CASES; seed++) {
      statuses.add(agree(SpreadBruteForceTest.tiny(new Random(seed)), OPTIONS, "tiny " + seed));
    }
    assertThat(statuses).containsExactlyInAnyOrder(SolveStatus.OPTIMAL, SolveStatus.INFEASIBLE);
  }

  private static SolveStatus agree(Problem problem, SolveOptions options, String label) {
    SolveResult base = new CpSatSolver().solve(problem, options);
    for (ModelVariant variant : ModelVariant.values()) {
      SolveResult result = new CpSatSolver(CpSolver::new, Set.of(variant)).solve(problem, options);
      assertThat(result.status()).as("%s, %s", variant, label).isEqualTo(base.status());
      if (base.timetable().isEmpty()) {
        continue;
      }
      VerificationReport expected =
          TimetableVerifier.verify(problem, base.timetable().orElseThrow());
      VerificationReport report =
          TimetableVerifier.verify(problem, result.timetable().orElseThrow());
      assertThat(report.violations()).as("%s, %s", variant, label).isEmpty();
      assertThat(result.objective())
          .as("%s, %s", variant, label)
          .hasValue(report.softScore().total());
      assertThat(result.objective()).as("%s, %s", variant, label).isEqualTo(base.objective());
      if (options.minimizeChangesFirst()) {
        assertThat(report.softScore().total(SoftConstraint.CHANGES))
            .as("%s, %s", variant, label)
            .isEqualTo(expected.softScore().total(SoftConstraint.CHANGES));
      }
    }
    return base.status();
  }

  /**
   * 3 Days of 3 periods with Lessons of several equal Sessions, two of them in a Simultaneous
   * block, spread rules, and at times a Pin or a Reference on some of those Sessions.
   */
  private static Problem repeatedSessions(Random random) {
    ProblemBuilder builder =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed"),
                    List.of(
                        new Period("P1", false), new Period("P2", false), new Period("P3", false))))
            .classGroup("G", 20)
            .subgroup("fr", 10, "G", "language")
            .subgroup("de", 10, "G", "language")
            .classGroup("H", 20)
            .weights(random.nextInt(3), random.nextInt(3), random.nextInt(3), random.nextInt(3));
    for (String id : List.of("T0", "T1", "T2")) {
      Set<Slot> undesired = new HashSet<>();
      for (int i = 0; i < random.nextInt(4); i++) {
        undesired.add(new Slot(random.nextInt(3), random.nextInt(3)));
      }
      builder.teacher(new Teacher(id, id, Set.of(), undesired, List.of(), List.of()));
    }
    builder
        .lesson("FR", "T0", "fr", 1, 1)
        .lesson("DE", "T1", "de", 1, 1)
        .block("B", "FR", "DE")
        .lesson("L", "T" + random.nextInt(3), "G", 1, 1, 1)
        .lesson("M", "T" + random.nextInt(3), "H", 2, 1, 1);
    // At times more Sessions than the Class group or the Teacher can take.
    if (random.nextBoolean()) {
      builder.lesson("N", "T" + random.nextInt(3), "H", 1, 1, 1);
    }
    for (int r = 0; r < 3; r++) {
      int minimum = random.nextInt(2);
      SpreadRule.Limit limit = twoDays(random, minimum);
      List<String> lessons = List.of(List.of("FR", "L", "M").get(r));
      if (random.nextInt(4) == 0) {
        builder.hardSpread("R" + r, lessons, limit);
      } else {
        builder.softSpread("R" + r, 1 + random.nextInt(5), lessons, limit);
      }
    }
    if (random.nextBoolean()) {
      builder.pin("L", random.nextInt(3), random.nextInt(3), random.nextInt(3));
    }
    List<Assignment> reference = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      if (random.nextBoolean()) {
        reference.add(at("L", i, random.nextInt(3), random.nextInt(3)));
      }
    }
    return builder.reference(reference.toArray(Assignment[]::new)).build();
  }

  @Test
  void interchangeableSessionsAreOrdered() {
    Problem problem = week().lesson("L", "T", "G", 1, 1, 1).build();

    assertThat(timetables(problem, false)).hasSize(24);
    assertThat(timetables(problem, false, ModelVariant.SYMMETRY_SLOTS)).hasSize(4);
    // Two Sessions on the same Day stay in either order.
    assertThat(timetables(problem, false, ModelVariant.SYMMETRY_DAYS)).hasSize(8);
  }

  @Test
  void eachLessonOfASimultaneousBlockIsOrderedOnItsOwn() {
    Problem problem =
        week()
            .teacher("U")
            .classGroup("H", 20)
            .lesson("L", "T", "G", 1, 1)
            .lesson("M", "U", "H", 1, 1)
            .block("B", "L", "M")
            .build();

    assertThat(timetables(problem, false)).hasSize(24);
    assertThat(timetables(problem, false, ModelVariant.SYMMETRY_SLOTS)).hasSize(6);
  }

  @Test
  void aPinnedSessionIsNotInterchangeable() {
    // Only Sessions 0 and 1 are ordered: the last one is pinned first in the week.
    Problem problem = week().lesson("L", "T", "G", 1, 1, 1).pin("L", 2, 0, 0).build();

    assertThat(timetables(problem, false, ModelVariant.SYMMETRY_SLOTS)).hasSize(3);
    assertThat(timetables(problem, false, ModelVariant.SYMMETRY_DAYS)).hasSize(4);
  }

  @Test
  void aSessionComparedWithTheReferenceIsNotInterchangeable() {
    ProblemBuilder builder =
        week().lesson("L", "T", "G", 1, 1).reference(at("L", 0, 1, 1), at("L", 1, 0, 0));
    Problem ignored = builder.build();
    Problem compared = builder.weights(0, 0, 0, 1).build();

    for (ModelVariant variant : List.of(ModelVariant.SYMMETRY_SLOTS, ModelVariant.SYMMETRY_DAYS)) {
      assertThat(timetables(compared, false, variant)).as("%s", variant).hasSize(12);
      // The two-phase solve counts the changes also when they weigh nothing.
      assertThat(timetables(ignored, true, variant)).as("%s", variant).hasSize(12);
    }
    assertThat(timetables(ignored, false, ModelVariant.SYMMETRY_SLOTS)).hasSize(6);
  }

  @Test
  void sessionsOfDifferentLengthsAreNotInterchangeable() {
    Problem problem = week().lesson("L", "T", "G", 2, 1).build();

    assertThat(timetables(problem, false, ModelVariant.SYMMETRY_SLOTS))
        .isEqualTo(timetables(problem, false));
  }

  @Test
  void theHintFollowsTheOrderOfTheSessions() {
    Problem problem =
        week()
            .room("R1", 30, "lab")
            .room("R2", 30, "lab")
            .lesson("L", List.of("T"), List.of("G"), List.of(1, 1, 1), "lab")
            // The hint, in the reverse order and with a different Room each.
            .reference(
                atRooms("L", 0, 1, 1, "R2"),
                atRooms("L", 1, 1, 0, "R1"),
                atRooms("L", 2, 0, 0, "R2"))
            .build();

    for (ModelVariant variant : List.of(ModelVariant.SYMMETRY_SLOTS, ModelVariant.SYMMETRY_DAYS)) {
      TimetableModel model = new TimetableModel(problem, Optional.empty(), false, Set.of(variant));
      CpSolver solver = new CpSolver();
      solver.getParameters().setFixVariablesToTheirHintedValue(true);

      assertThat(solver.solve(model.cpModel())).as("%s", variant).isEqualTo(CpSolverStatus.OPTIMAL);
      assertThat(model.timetable(solver).assignments())
          .containsExactly(
              atRooms("L", 0, 0, 0, "R2"),
              atRooms("L", 1, 1, 0, "R1"),
              atRooms("L", 2, 1, 1, "R2"));
    }
  }

  @Test
  void theDayStrategyDecidesTheDaysOfTheLessonsUnderSoftSpreadRules() {
    Problem problem =
        week()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed"),
                    List.of(new Period("P1", false), new Period("P2", false))))
            .lesson("L", "T", "G", 1, 1)
            .lesson("M", "T", "G", 1)
            .lesson("N", "T", "G", 1)
            .softSpread("soft", 1, List.of("L", "M"), ProblemBuilder.limit(0, 1, 0))
            .hardSpread("hard", List.of("N"), ProblemBuilder.limit(0, 1, 0))
            .build();

    CpModelProto proto = model(problem, ModelVariant.DAY_STRATEGY).cpModel().model();

    assertThat(proto.getSearchStrategyList()).hasSize(1);
    // The Lesson with more Sessions first, on every other Day and then the rest. N has no soft
    // rule.
    assertThat(proto.getSearchStrategy(0).getExprsList())
        .extracting(e -> proto.getVariables(e.getVars(0)).getName())
        .containsExactly(
            names("L#0 0", "L#1 0", "L#0 2", "L#1 2", "L#0 1", "L#1 1", "M#0 0", "M#0 2", "M#0 1"));
    assertThat(model(problem).cpModel().model().getSearchStrategyList()).isEmpty();
  }

  @Test
  void theDayStrategySurvivesPresolve() {
    // More than presolve can solve on its own.
    Problem problem = repeatedSessions(new Random(1));
    TimetableModel model = model(problem, ModelVariant.DAY_STRATEGY);
    CpSolver solver = new CpSolver();
    solver
        .getParameters()
        .setNumWorkers(8)
        .setLogSearchProgress(true)
        .setLogToStdout(false)
        .setLogToResponse(true);

    solver.solve(model.cpModel());

    assertThat(solver.response().getSolveLog().split("Presolved optimization model", 2))
        .hasSize(2)
        .satisfies(parts -> assertThat(parts[1]).contains("Search strategy:"));
  }

  @Test
  void theDayHintCoversEveryVariable() {
    ProblemBuilder builder =
        week()
            .weights(1, 1, 0, 0)
            .lesson("L", "T", "G", 1, 1)
            .softSpread("soft", 3, List.of("L"), ProblemBuilder.limit(0, 1, 0))
            .reference(at("L", 0, 0, 0), at("L", 1, 0, 1));

    TimetableModel model =
        model(builder.build(), ModelVariant.DAY_HINT, ModelVariant.SYMMETRY_DAYS);
    CpModelProto proto = model.cpModel().model();

    assertThat(proto.getSolutionHint().getVarsList()).hasSize(proto.getVariablesCount());
    CpSolver solver = new CpSolver();
    solver.getParameters().setFixVariablesToTheirHintedValue(true);
    assertThat(solver.solve(model.cpModel())).isEqualTo(CpSolverStatus.OPTIMAL);
    // Both Sessions on Monday: one over the spread and over the rule.
    assertThat(Math.round(solver.objectiveValue())).isEqualTo(4);
  }

  @Test
  void aHintThatBreaksAHardConstraintStaysPartial() {
    // Both Sessions at once, so the Teacher clashes.
    Problem problem =
        week().lesson("L", "T", "G", 1, 1).reference(at("L", 0, 0, 0), at("L", 1, 0, 0)).build();

    CpModelProto proto = model(problem, ModelVariant.DAY_HINT).cpModel().model();

    // x of both Sessions at the four Slots.
    assertThat(proto.getSolutionHint().getVarsList()).hasSize(8);
  }

  /** The names of the x of each "Session Day", at both periods of the Day. */
  private static String[] names(String... sessionDays) {
    return Arrays.stream(sessionDays)
        .map(text -> text.split(" ", -1))
        .flatMap(part ->
            IntStream.range(0, 2)
                .mapToObj(
                    period -> "x " + part[0] + " " + new Slot(Integer.parseInt(part[1]), period)))
        .toArray(String[]::new);
  }

  private static TimetableModel model(Problem problem, ModelVariant... variants) {
    return new TimetableModel(problem, Optional.empty(), false, Set.of(variants));
  }

  /** At least {@code minimum} Sessions, and at most one more, on one or two of the three Days. */
  private static SpreadRule.Limit twoDays(Random random, int minimum) {
    int first = random.nextInt(3);
    int second = random.nextInt(3);
    Set<Integer> days = new HashSet<>(List.of(first, second));
    return new SpreadRule.Limit(days, minimum, minimum + random.nextInt(2));
  }

  /** 2 Days of 2 periods, with the Teacher T and the Class group G. */
  private static ProblemBuilder week() {
    return problem()
        .grid(
            new TimeGrid(
                List.of("Mon", "Tue"), List.of(new Period("P1", false), new Period("P2", false))))
        .teacher("T")
        .classGroup("G", 20);
  }

  /** Every timetable of the model's constraints. */
  private static Set<Map<SessionId, Slot>> timetables(
      Problem problem, boolean countChanges, ModelVariant... variants) {
    TimetableModel model =
        new TimetableModel(problem, Optional.empty(), countChanges, Set.of(variants));
    model.cpModel().getBuilder().clearObjective().clearSolutionHint();
    CpSolver solver = new CpSolver();
    solver.getParameters().setEnumerateAllSolutions(true).setNumWorkers(1);
    Set<Map<SessionId, Slot>> found = new HashSet<>();
    CpSolverStatus status =
        solver.solve(
            model.cpModel(),
            new CpSolverSolutionCallback() {
              @Override
              public void onSolutionCallback() {
                found.add(
                    model.timetable(this::booleanValue).assignments().stream()
                        .collect(Collectors.toMap(Assignment::session, Assignment::start)));
              }
            });
    assertThat(status).isEqualTo(CpSolverStatus.OPTIMAL);
    return found;
  }
}
