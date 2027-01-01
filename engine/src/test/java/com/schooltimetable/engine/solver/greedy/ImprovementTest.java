package com.schooltimetable.engine.solver.greedy;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.solver.Cancellation;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The improvement pass: still feasible, never worse, and scored as the Verifier scores. */
class ImprovementTest {

  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(10));

  private static SolveResult plain(Problem problem) {
    return new GreedySolver().solve(problem, OPTIONS);
  }

  private static SolveResult improved(Problem problem) {
    return GreedyImprove.solver().solve(problem, OPTIONS);
  }

  /** Asserts a timetable without violations, scored as the Verifier does, and returns its score. */
  private static long certified(Problem problem, SolveResult result) {
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    VerificationReport report = TimetableVerifier.verify(problem, result.timetable().orElseThrow());
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
    return report.softScore().total();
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

  /** A Teacher of a one-day grid who would rather not teach in the given period. */
  private static Teacher avoiding(String id, int period) {
    return new Teacher(id, id, Set.of(), Set.of(new Slot(0, period)));
  }

  @Test
  void neverWorsensAFeasibleTimetableOfRandomProblems() {
    int feasible = 0;
    int better = 0;
    for (int seed = 0; seed < 300; seed++) {
      Problem problem = RandomProblems.problem(seed, 6, 4, 8 + seed % 25);
      SolveResult before = plain(problem);
      SolveResult after = improved(problem);
      assertThat(after.status()).as("seed %d", seed).isEqualTo(before.status());
      if (before.status().hasTimetable()) {
        feasible++;
        long score = certified(problem, after);
        assertThat(score).as("seed %d", seed).isLessThanOrEqualTo(before.objective().getAsLong());
        better += score < before.objective().getAsLong() ? 1 : 0;
      }
    }
    assertThat(feasible).isGreaterThan(50);
    assertThat(better).isGreaterThan(feasible / 2);
  }

  /** "a" takes P1 first, which leaves "b" the period its Teacher avoids. */
  @Test
  void swapsTwoSessionsThatGreedyPutTheWrongWayRound() {
    Problem problem =
        oneDay(2)
            .teacher("ana")
            .teacher(avoiding("bea", 1))
            .classGroup("1A", 25)
            .weights(0, 0, 1, 0)
            .lesson("a", "ana", "1A", 1)
            .lesson("b", "bea", "1A", 1)
            .build();

    assertThat(plain(problem).objective()).hasValue(1);
    SolveResult result = improved(problem);

    assertThat(certified(problem, result)).isZero();
    assertThat(result.timetable().orElseThrow().assignments())
        .containsExactly(at("a", 0, 0, 1), at("b", 0, 0, 0));
  }

  @Test
  void swapsABlockAsAWholeAndLeavesThePinWhereItIs() {
    Problem problem =
        oneDay(3)
            .teacher("ana")
            .teacher("fia")
            .teacher(avoiding("bea", 1))
            .teacher("eva")
            .classGroup("1A", 25)
            .subgroup("fr", 12, "1A", "language")
            .subgroup("de", 13, "1A", "language")
            .weights(0, 0, 1, 0)
            .lesson("a", "ana", "fr", 1)
            .lesson("a2", "fia", "de", 1)
            .lesson("b", "bea", "1A", 1)
            .lesson("c", "eva", "1A", 1)
            .block("language", "a", "a2")
            .pin("c", 0, 0, 2)
            .build();

    assertThat(plain(problem).objective()).hasValue(1);
    SolveResult result = improved(problem);

    assertThat(certified(problem, result)).isZero();
    assertThat(result.timetable().orElseThrow().assignments())
        .containsExactly(at("a", 0, 0, 1), at("a2", 0, 0, 1), at("b", 0, 0, 0), at("c", 0, 0, 2));
  }

  /** The hard minimum keeps both Sessions of "math" on Tuesday, whatever its Teacher would like. */
  @Test
  void keepsAHardSpreadMinimum() {
    Set<Slot> tuesday =
        IntStream.range(0, 6).mapToObj(p -> new Slot(1, p)).collect(Collectors.toSet());
    Teacher ana = new Teacher("ana", "ana", Set.of(), tuesday);
    Problem problem =
        problem()
            .teacher(ana)
            .classGroup("1A", 25)
            .weights(0, 0, 1, 0)
            .lesson("math", "ana", "1A", 1, 1)
            .hardSpread("r", List.of("math"), limit(2, 2, 1))
            .build();

    SolveResult result = improved(problem);

    assertThat(certified(problem, result)).isEqualTo(2);
    assertThat(result.timetable().orElseThrow().assignments())
        .allSatisfy(a -> assertThat(a.start().day()).isEqualTo(1));
  }

  // A repaired one: the construction of it gets stuck, and it has a Pin and a Reference.
  private static final Problem REPAIRED = RandomProblems.problem(149, 6, 4, 32);

  @Test
  void improvesARepairedTimetableTheSameWayEveryTime() {
    long before = certified(REPAIRED, plain(REPAIRED));

    SolveResult first = improved(REPAIRED);
    SolveResult second = improved(REPAIRED);

    assertThat(certified(REPAIRED, first)).isLessThan(before);
    assertThat(second.timetable()).isEqualTo(first.timetable());
  }

  /** The times the solve has asked to stop, and what happens on the given one. */
  private static final class Polls implements UnaryOperator<BooleanSupplier> {

    private final int at;
    private final Runnable then;
    private int count;

    Polls(int at, Runnable then) {
      this.at = at;
      this.then = then;
    }

    @Override
    public BooleanSupplier apply(BooleanSupplier stopped) {
      return () -> {
        if (++count == at) {
          then.run();
        }
        return stopped.getAsBoolean();
      };
    }
  }

  /** The construction completes this one, so every poll is one of the pass, before a move. */
  private static final Problem LARGE = RandomProblems.referenceSized(1);

  private static final int STOP_AT = 2_000;

  /** Feasible, part of the way down, and the last timetable that was reported. */
  private static void assertBestSoFar(SolveResult result, Polls polls, List<Long> reported) {
    assertThat(polls.count).isEqualTo(STOP_AT);
    long score = certified(LARGE, result);
    assertThat(score).isLessThan(plain(LARGE).objective().getAsLong());
    assertThat(reported).isSortedAccordingTo((a, b) -> Long.compare(b, a)).endsWith(score);
  }

  @Test
  void keepsTheBestTimetableWhenTheTimeLimitEndsDuringThePass() {
    long[] now = {0};
    Duration limit = Duration.ofSeconds(1);
    Polls polls = new Polls(STOP_AT, () -> now[0] = limit.toNanos() + 1);
    List<Long> reported = new ArrayList<>();

    SolveResult result =
        new GreedySolver(() -> now[0], polls, true)
            .solve(
                LARGE,
                new SolveOptions(limit),
                progress -> reported.add(progress.objective()),
                new Cancellation());

    assertBestSoFar(result, polls, reported);
    assertThat(result.elapsed()).isGreaterThan(limit);
  }

  @Test
  void keepsTheBestTimetableWhenCancelledDuringThePass() {
    Cancellation cancellation = new Cancellation();
    Polls polls = new Polls(STOP_AT, cancellation::cancel);
    List<Long> scores = new ArrayList<>();

    SolveResult result =
        new GreedySolver(System::nanoTime, polls, true)
            .solve(LARGE, OPTIONS, progress -> scores.add(progress.objective()), cancellation);

    assertBestSoFar(result, polls, scores);
  }
}
