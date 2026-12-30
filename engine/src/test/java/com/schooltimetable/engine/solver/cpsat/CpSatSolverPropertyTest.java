package com.schooltimetable.engine.solver.cpsat;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.atRooms;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.UndesiredSet;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.EntityKind;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** S4.1 and S4.2 on random Problems, with soft and hard Teacher limits. */
class CpSatSolverPropertyTest {

  private static final int CASES = 40;
  // Only a cap: idle, each case is proven in under 1 s, but a loaded machine needs far more.
  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(30));
  private static final List<String> STUDENT_SETS = List.of("A", "B", "A-fr", "A-de", "A-lab");

  @Test
  void randomProblemsPassTheVerifierWithTheSameScore() {
    Set<SolveStatus> statuses = EnumSet.noneOf(SolveStatus.class);
    Set<SoftConstraint> penalised = EnumSet.noneOf(SoftConstraint.class);
    for (long seed = 0; seed < CASES; seed++) {
      long current = seed;
      Problem problem = randomProblem(new Random(seed));
      SolveResult result = new CpSatSolver().solve(problem, OPTIONS);
      statuses.add(result.status());
      result
          .timetable()
          .ifPresent(timetable -> {
            VerificationReport report = TimetableVerifier.verify(problem, timetable);
            assertThat(report.violations()).as("seed %d", current).isEmpty();
            assertThat(result.objective()).hasValue(report.softScore().total());
            report.softScore().penalties().forEach(p -> penalised.add(p.constraint()));
          });
    }
    // Guards against a generator too weak to exercise the property.
    assertThat(statuses).contains(SolveStatus.OPTIMAL, SolveStatus.INFEASIBLE);
    assertThat(penalised).containsExactlyInAnyOrder(SoftConstraint.values());
  }

  @Test
  void randomSpreadRulesAgreeWithTheVerifier() {
    Set<SolveStatus> statuses = EnumSet.noneOf(SolveStatus.class);
    long penalised = 0;
    for (long seed = 0; seed < CASES; seed++) {
      long current = seed;
      Random random = new Random(seed);
      Problem problem = withSpreadRules(randomProblem(random), random);
      SolveResult result = new CpSatSolver().solve(problem, OPTIONS);
      statuses.add(result.status());
      if (result.timetable().isPresent()) {
        VerificationReport report =
            TimetableVerifier.verify(problem, result.timetable().orElseThrow());
        assertThat(report.violations()).as("seed %d", current).isEmpty();
        assertThat(result.objective()).hasValue(report.softScore().total());
        penalised +=
            report.softScore().penalties().stream()
                .filter(p -> p.entityKind() == EntityKind.SPREAD_RULE)
                .count();
      }
    }
    assertThat(statuses).contains(SolveStatus.OPTIMAL, SolveStatus.INFEASIBLE);
    assertThat(penalised).isPositive();
  }

  /** The same Problem with random hard and soft rules over groups of Lessons and Day sets. */
  private static Problem withSpreadRules(Problem problem, Random random) {
    List<SpreadRule> rules = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      List<String> lessons =
          problem.lessons().stream().map(Lesson::id).filter(id -> random.nextInt(3) == 0).toList();
      List<SpreadRule.Limit> limits = new ArrayList<>();
      boolean hard = i < 2;
      for (int set = 0; set <= random.nextInt(3); set++) {
        Set<Integer> days =
            IntStream.range(0, 5)
                .filter(day -> random.nextBoolean())
                .boxed()
                .collect(Collectors.toSet());
        int minimum = hard ? 0 : random.nextInt(3);
        int maximum = hard ? 2 + random.nextInt(3) : minimum + random.nextInt(2);
        limits.add(new SpreadRule.Limit(days, minimum, maximum));
      }
      rules.add(
          new SpreadRule(
              "r" + i,
              lessons,
              limits,
              hard ? OptionalInt.empty() : OptionalInt.of(1 + random.nextInt(5))));
    }
    return new Problem(
        problem.timeGrid(),
        problem.teachers(),
        problem.studentSets(),
        problem.rooms(),
        problem.subjects(),
        problem.lessons(),
        problem.blocks(),
        problem.pins(),
        problem.weights(),
        problem.reference(),
        rules);
  }

  @Test
  void multiRoleProblemsPassTheVerifierWithTheSameScore() {
    Set<SolveStatus> statuses = EnumSet.noneOf(SolveStatus.class);
    boolean changed = false;
    int greedySolved = 0;
    for (long seed = 0; seed < CASES; seed++) {
      long current = seed;
      Problem problem = randomMultiRoleProblem(new Random(seed));
      SolveResult result = new CpSatSolver().solve(problem, OPTIONS);
      statuses.add(result.status());
      if (result.timetable().isPresent()) {
        VerificationReport report = TimetableVerifier.verify(problem, result.timetable().get());
        assertThat(report.violations()).as("seed %d", current).isEmpty();
        assertThat(result.objective()).as("seed %d", current).hasValue(report.softScore().total());
        changed |= report.softScore().total(SoftConstraint.CHANGES) > 0;
      }
      SolveResult greedy = new GreedySolver().solve(problem, OPTIONS);
      if (greedy.timetable().isPresent()) {
        greedySolved++;
        VerificationReport report = TimetableVerifier.verify(problem, greedy.timetable().get());
        assertThat(report.violations()).as("greedy, seed %d", current).isEmpty();
        assertThat(greedy.objective())
            .as("greedy, seed %d", current)
            .hasValue(report.softScore().total());
      }
    }
    assertThat(statuses).contains(SolveStatus.OPTIMAL, SolveStatus.INFEASIBLE);
    assertThat(changed).isTrue();
    assertThat(greedySolved).isPositive();
  }

  /** Lessons of 0 to 3 roles, with Pins and a Reference that name Rooms by role. */
  private static Problem randomMultiRoleProblem(Random random) {
    ProblemBuilder builder =
        problem()
            .room("G1", 30, "gym")
            .room("G2", 30, "gym")
            .room("C1", 30, "court")
            .weights(random.nextInt(4), random.nextInt(4), 0, 1 + random.nextInt(3));
    List<List<String>> types =
        List.of(
            List.of("gym", "court"),
            List.of("gym", "gym"),
            List.of("court", "gym", "gym"),
            List.of("court"),
            List.of());
    List<String> rooms = List.of("G1", "G2", "C1");
    List<Assignment> reference = new ArrayList<>();
    for (int i = 0; i < 3 + random.nextInt(5); i++) {
      String id = "L" + i;
      List<String> roles = types.get(random.nextInt(types.size()));
      builder
          .teacher("T" + i)
          .classGroup("A" + i, 20)
          .lesson(
              id,
              List.of("T" + i),
              List.of("A" + i),
              random.nextInt(3) == 0 ? List.of(2, 1) : List.of(1, 1),
              roles);
      if (random.nextInt(3) == 0) {
        String[] pinned = new String[roles.size()];
        for (int role = 0; role < pinned.length; role++) {
          if (random.nextBoolean()) {
            pinned[role] = roles.get(role).equals("court") ? "C1" : "G" + (1 + random.nextInt(2));
          }
        }
        // Period 0 or 1, so that a Double period still fits.
        builder.pinRooms(id, 0, random.nextInt(2), random.nextInt(2), pinned);
      }
      reference.add(
          atRooms(
              id,
              0,
              random.nextInt(2),
              random.nextInt(2),
              random
                  .ints(random.nextInt(4), 0, rooms.size())
                  .mapToObj(rooms::get)
                  .toArray(String[]::new)));
    }
    return builder
        .grid(
            new TimeGrid(
                List.of("Mon", "Tue"),
                List.of(new Period("P1", false), new Period("P2", false), new Period("P3", false))))
        .reference(reference.toArray(Assignment[]::new))
        .build();
  }

  private static Problem randomProblem(Random random) {
    ProblemBuilder builder =
        problem()
            .studentSet(classGroup(random, "A", 20))
            .studentSet(classGroup(random, "B", 25))
            .subgroup("A-fr", 10, "A", "language")
            .subgroup("A-de", 10, "A", "language")
            .subgroup("A-lab", 10, "A", "lab")
            .room("R1", 45, "lab")
            .room("R2", 20, "lab")
            .weights(random.nextInt(4), random.nextInt(4), random.nextInt(4), random.nextInt(4));
    for (String id : List.of("T0", "T1", "T2")) {
      builder.teacher(
          new Teacher(
              id,
              id,
              randomSlots(random, 6),
              randomSlots(random, 6),
              randomSets(random),
              randomLimits(random)));
    }
    List<Assignment> reference = new ArrayList<>();
    for (int i = 0; i < 6 + random.nextInt(6); i++) {
      String id = "L" + i;
      List<Integer> lengths = new ArrayList<>();
      for (int s = 0; s <= random.nextInt(3); s++) {
        lengths.add(1 + random.nextInt(2));
        if (random.nextBoolean()) {
          reference.add(at(id, s, random.nextInt(5), random.nextInt(6), "R1"));
        }
      }
      String teacher = "T" + random.nextInt(3);
      List<String> sets = List.of(STUDENT_SETS.get(random.nextInt(STUDENT_SETS.size())));
      if (random.nextInt(4) == 0) {
        builder.lesson(id, List.of(teacher), sets, lengths, "lab");
      } else {
        builder.lesson(id, List.of(teacher), sets, lengths);
      }
    }
    builder.teacher("T3").teacher("T4");
    builder.lesson("FR", "T3", "A-fr", 2, 1).lesson("DE", "T4", "A-de", 2, 1);
    builder.block("B", "FR", "DE");
    if (random.nextBoolean()) {
      builder.pin("FR", 0, 0, 0).pin("FR", 1, 0, 3);
    }
    return builder.reference(reference.toArray(Assignment[]::new)).build();
  }

  private static StudentGroup classGroup(Random random, String id, int size) {
    return new StudentGroup(id, id, size, Optional.empty(), Optional.empty(), randomSets(random));
  }

  private static List<TeacherLimit> randomLimits(Random random) {
    List<TeacherLimit> limits = new ArrayList<>();
    if (random.nextBoolean()) {
      limits.add(
          TeacherLimit.soft(TeacherLimit.Kind.DAYS, 1 + random.nextInt(3), 1 + random.nextInt(5)));
    }
    if (random.nextBoolean()) {
      limits.add(
          TeacherLimit.soft(
              TeacherLimit.Kind.PERIODS_PER_DAY, 1 + random.nextInt(2), 1 + random.nextInt(5)));
    }
    if (random.nextInt(4) == 0) {
      limits.add(TeacherLimit.hard(TeacherLimit.Kind.DAYS, 4));
      limits.add(TeacherLimit.hard(TeacherLimit.Kind.PERIODS_PER_DAY, 4));
    }
    return limits;
  }

  private static List<UndesiredSet> randomSets(Random random) {
    List<UndesiredSet> sets = new ArrayList<>();
    for (int i = 0; i < random.nextInt(3); i++) {
      sets.add(new UndesiredSet(randomSlots(random, 10), 1 + random.nextInt(5)));
    }
    return sets;
  }

  private static Set<Slot> randomSlots(Random random, int upTo) {
    Set<Slot> slots = new HashSet<>();
    for (int i = 0; i < random.nextInt(upTo + 1); i++) {
      slots.add(new Slot(random.nextInt(5), random.nextInt(6)));
    }
    return slots;
  }
}
