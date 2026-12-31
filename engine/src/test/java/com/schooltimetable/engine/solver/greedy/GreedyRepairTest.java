package com.schooltimetable.engine.solver.greedy;

import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Instances where the construction alone gets stuck, and what it completes stays as it was. */
class GreedyRepairTest {

  private static SolveResult solve(Problem problem, Duration limit) {
    return new GreedySolver().solve(problem, new SolveOptions(limit));
  }

  /** Solves, asserts a complete timetable certified by the Verifier and returns it. */
  private static Timetable repaired(Problem problem) {
    SolveResult result = solve(problem, Duration.ofSeconds(10));
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    Timetable timetable = result.timetable().orElseThrow();
    VerificationReport report = TimetableVerifier.verify(problem, timetable);
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
    assertThat(timetable.assignments())
        .extracting(a -> a.session())
        .containsExactlyElementsOf(problem.sessions().stream().map(s -> s.id()).toList());
    return timetable;
  }

  private static ProblemBuilder oneDay(int periods) {
    return problem()
        .grid(
            new TimeGrid(
                List.of("Mon"),
                IntStream.rangeClosed(1, periods)
                    .mapToObj(p -> new Period("P" + p, false))
                    .toList()));
  }

  /** A Teacher of a one-day grid of three periods, unavailable in the given one. */
  private static Teacher busyAt(String id, int period) {
    return new Teacher(id, id, Set.of(new Slot(0, period)), Set.of());
  }

  @Test
  void movesAnEarlierSessionWhenALaterOneHasNoStartLeft() {
    Problem problem =
        oneDay(3)
            .teacher(busyAt("ana", 2))
            .teacher(busyAt("bea", 0))
            .teacher(busyAt("eva", 2))
            .classGroup("1A", 25)
            .lesson("a", "ana", "1A", 1)
            .lesson("b", "bea", "1A", 1)
            .lesson("c", "eva", "1A", 1)
            .build();

    repaired(problem);
  }

  @Test
  void movesABlockAsAWhole() {
    Problem problem =
        oneDay(3)
            .teacher(busyAt("ana", 2))
            .teacher(busyAt("bea", 0))
            .teacher(busyAt("eva", 2))
            .teacher("fia")
            .classGroup("1A", 25)
            .subgroup("fr", 12, "1A", "language")
            .subgroup("de", 13, "1A", "language")
            .lesson("a", "ana", "fr", 1)
            .lesson("a2", "fia", "de", 1)
            .lesson("b", "bea", "1A", 1)
            .lesson("c", "eva", "1A", 1)
            .block("language", "a", "a2")
            .build();

    repaired(problem);
  }

  @Test
  void movesSessionsOutOfTheWayOfAHardDailyMaximum() {
    Teacher ana =
        new Teacher(
            "ana",
            "ana",
            Set.of(),
            Set.of(),
            List.of(),
            List.of(TeacherLimit.hard(TeacherLimit.Kind.PERIODS_PER_DAY, 1)));
    Problem problem =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue"),
                    List.of(new Period("P1", false), new Period("P2", false))))
            .teacher(ana)
            // Both Lessons can start on Monday or Tuesday P1 only for a, on Monday only for b.
            .teacher(new Teacher("bea", "bea", Set.of(new Slot(1, 0), new Slot(1, 1)), Set.of()))
            .teacher(new Teacher("eva", "eva", Set.of(new Slot(0, 1), new Slot(1, 1)), Set.of()))
            .classGroup("1A", 25)
            .classGroup("1B", 25)
            .lesson("a", List.of("ana", "eva"), List.of("1A"), List.of(1))
            .lesson("b", List.of("ana", "bea"), List.of("1B"), List.of(1))
            .build();

    repaired(problem);
  }

  @Test
  void movesAnEarlierSessionOutOfTheOnlyRoomOfARole() {
    Problem problem =
        oneDay(3)
            .teacher(busyAt("ana", 2))
            .teacher(busyAt("bea", 0))
            .teacher(busyAt("eva", 2))
            .classGroup("1A", 25)
            .classGroup("1B", 25)
            .classGroup("1C", 25)
            .room("lab", 30, "lab")
            .lesson("a", List.of("ana"), List.of("1A"), List.of(1), "lab")
            .lesson("b", List.of("bea"), List.of("1B"), List.of(1), "lab")
            .lesson("c", List.of("eva"), List.of("1C"), List.of(1), "lab")
            .build();

    repaired(problem);
  }

  /** The hard minimum only holds with both Sessions on Tuesday, where another Lesson sits. */
  @Test
  void movesTheOtherLessonOutOfTheOnlyDayThatMeetsAHardMinimum() {
    Problem problem =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed"),
                    List.of(new Period("P1", false), new Period("P2", false))))
            .teacher("T0")
            .teacher("T1")
            .classGroup("G0", 20)
            .classGroup("G1", 20)
            .weights(0, 1, 0, 0)
            .lesson("L0", "T0", "G1", 1, 1)
            .lesson("L1", "T0", "G0", 1, 1)
            .softSpread("R0", 6, List.of("L1"), limit(0, 0, 2, 1))
            .hardSpread(
                "R1", List.of("L0"), limit(2, 2, 1, 2, 0), limit(2, 2, 2, 1), limit(2, 3, 1, 0))
            .build();

    repaired(problem);
  }

  @Test
  void tellsApartTwoHardSpreadRulesWithTheSameLimit() {
    Problem problem =
        problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue"),
                    List.of(new Period("P1", false), new Period("P2", false))))
            // "a" takes Monday first, and only Monday serves "z".
            .teacher(new Teacher("ana", "ana", Set.of(new Slot(0, 1), new Slot(1, 1)), Set.of()))
            .teacher(new Teacher("bea", "bea", Set.of(new Slot(1, 0), new Slot(1, 1)), Set.of()))
            .classGroup("1A", 25)
            .classGroup("1B", 25)
            .lesson("a", "ana", "1A", 1)
            .lesson("z", "bea", "1B", 1)
            .hardSpread("own", List.of("z"), limit(0, 1, 0))
            .hardSpread("both", List.of("a", "z"), limit(0, 1, 0))
            .build();

    repaired(problem);
  }

  @Test
  void movesASessionToTheDaysOfAHardSpreadMinimum() {
    Problem problem =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1, 1)
            .hardSpread("r", List.of("math"), limit(2, 2, 4))
            .build();

    repaired(problem);
  }

  /** The repair gives up after a number of moves, not after a time. */
  @Test
  void givesUpLongBeforeTheLimitWhenNoFeasibleTimetableExists() {
    Problem problem =
        oneDay(3)
            .teacher(busyAt("ana", 2))
            .teacher(busyAt("bea", 2))
            .teacher(busyAt("eva", 2))
            .classGroup("1A", 25)
            .lesson("a", "ana", "1A", 1)
            .lesson("b", "bea", "1A", 1)
            .lesson("c", "eva", "1A", 1)
            .build();

    for (int run = 0; run < 2; run++) {
      SolveResult result = solve(problem, Duration.ofSeconds(60));

      assertThat(result.status()).isEqualTo(SolveStatus.UNKNOWN);
      assertThat(result.timetable()).isEmpty();
      assertThat(result.objective()).isEmpty();
      assertThat(result.elapsed()).isLessThan(Duration.ofSeconds(10));
    }
  }

  /** The fingerprints were taken before the repair phase existed. */
  @Test
  void keepsTheTimetableTheConstructionCompletes() {
    assertThat(fingerprint(RandomProblems.referenceSized(1))).isEqualTo(-953137746);
    assertThat(fingerprint(RandomProblems.problem(7, 6, 4, 12))).isEqualTo(1880588818);
  }

  private static int fingerprint(Problem problem) {
    return repaired(problem).assignments().toString().hashCode();
  }
}
