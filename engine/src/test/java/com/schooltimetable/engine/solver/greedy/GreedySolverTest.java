package com.schooltimetable.engine.solver.greedy;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.atRooms;
import static com.schooltimetable.engine.ProblemBuilder.limit;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.model.UndesiredSet;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.SolveStatus;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GreedySolverTest {

  private static final SolveOptions OPTIONS = new SolveOptions(Duration.ofSeconds(10));

  private static SolveResult solve(Problem problem) {
    return new GreedySolver().solve(problem, OPTIONS);
  }

  /** Solves, asserts the result is certified by the Verifier and returns the Assignments. */
  private static List<Assignment> solved(Problem problem) {
    SolveResult result = solve(problem);
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    Timetable timetable = result.timetable().orElseThrow();
    VerificationReport report = TimetableVerifier.verify(problem, timetable);
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective()).hasValue(report.softScore().total());
    return timetable.assignments();
  }

  private static void assertUnknown(SolveResult result) {
    assertThat(result.status()).isEqualTo(SolveStatus.UNKNOWN);
    assertThat(result.timetable()).isEmpty();
    assertThat(result.objective()).isEmpty();
  }

  private static Teacher teacher(String id, Set<Slot> unavailable, Set<Slot> undesired) {
    return new Teacher(id, id, unavailable, undesired);
  }

  /** Every Slot of the default grid except the given ones. */
  private static Set<Slot> allBut(Slot... free) {
    Set<Slot> slots = new HashSet<>();
    for (int day = 0; day < 5; day++) {
      for (int period = 0; period < 6; period++) {
        slots.add(new Slot(day, period));
      }
    }
    List.of(free).forEach(slots::remove);
    return slots;
  }

  @Test
  void placesEverySessionWithoutViolationsInSlotOrder() {
    Problem problem =
        problem().teacher("ana").classGroup("1A", 25).lesson("math", "ana", "1A", 2, 1).build();

    assertThat(solved(problem)).containsExactly(at("math", 0, 0, 0), at("math", 1, 0, 2));
  }

  @Test
  void honoursPinsAndChoosesARoomForAPinWithoutOne() {
    Problem problem =
        problem()
            .teacher("ana")
            .teacher("bea")
            .classGroup("1A", 25)
            .classGroup("1B", 25)
            .room("lab1", 30, "lab")
            .room("lab2", 30, "lab")
            .lesson("chem", List.of("ana"), List.of("1A"), List.of(1), "lab")
            .lesson("phys", List.of("bea"), List.of("1B"), List.of(1), "lab")
            .pin("chem", 0, 2, 4)
            .pin("phys", 0, 2, 4, "lab1")
            .build();

    assertThat(solved(problem))
        .containsExactly(at("chem", 0, 2, 4, "lab2"), at("phys", 0, 2, 4, "lab1"));
  }

  @Test
  void placesTheLessonWithFewestStartsFirst() {
    Problem problem =
        problem()
            .teacher("ana")
            .teacher(teacher("bea", allBut(new Slot(0, 0)), Set.of()))
            .classGroup("1A", 25)
            .lesson("a", "ana", "1A", 1)
            .lesson("b", "bea", "1A", 1)
            .build();

    assertThat(solved(problem)).containsExactly(at("a", 0, 0, 1), at("b", 0, 0, 0));
  }

  @Test
  void placesABlockAtTheSameStarts() {
    Problem problem =
        problem()
            .teacher("ana")
            .teacher(
                teacher("bea", allBut(new Slot(1, 0), new Slot(1, 1), new Slot(3, 5)), Set.of()))
            .classGroup("1A", 25)
            .subgroup("fr", 12, "1A", "language")
            .subgroup("de", 13, "1A", "language")
            .lesson("french", "ana", "fr", 1, 2)
            .lesson("german", "bea", "de", 2, 1)
            .block("language", "french", "german")
            .build();

    assertThat(solved(problem))
        .containsExactly(
            at("french", 0, 3, 5),
            at("french", 1, 1, 0),
            at("german", 0, 1, 0),
            at("german", 1, 3, 5));
  }

  @Test
  void placesBlockPartnersOfPinsAtThePinnedStartsWhateverTheirPosition() {
    Problem problem =
        problem()
            .teacher("ana")
            .teacher("bea")
            .teacher("eva")
            .classGroup("1A", 25)
            .subgroup("fr", 12, "1A", "language")
            .subgroup("de", 13, "1A", "language")
            .classGroup("1B", 25)
            .lesson("french", "ana", "fr", 1, 1)
            .lesson("german", "bea", "de", 1, 1)
            .lesson("art", "eva", "1A", 1)
            .block("language", "french", "german")
            .pin("french", 0, 0, 0)
            .pin("german", 1, 1, 0)
            .build();

    assertThat(solved(problem))
        .containsExactlyInAnyOrder(
            at("french", 0, 0, 0),
            at("german", 0, 0, 0),
            at("french", 1, 1, 0),
            at("german", 1, 1, 0),
            at("art", 0, 0, 1));
  }

  @Test
  void givesTheOnlyLargeRoomToTheLargestLessonOfABlock() {
    Problem problem =
        problem()
            .teacher("ana")
            .teacher("bea")
            .classGroup("1A", 30)
            .subgroup("small", 10, "1A", "lab")
            .subgroup("big", 20, "1A", "lab")
            .room("r1", 20, "lab")
            .room("r2", 10, "lab")
            .lesson("a", List.of("ana"), List.of("small"), List.of(1), "lab")
            .lesson("b", List.of("bea"), List.of("big"), List.of(1), "lab")
            .block("labs", "a", "b")
            .build();

    assertThat(solved(problem)).containsExactly(at("a", 0, 0, 0, "r2"), at("b", 0, 0, 0, "r1"));
  }

  @Test
  void breaksRoomTiesByRoomId() {
    Problem problem =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .room("lab2", 30, "lab")
            .room("lab1", 30, "lab")
            .lesson("chem", List.of("ana"), List.of("1A"), List.of(1), "lab")
            .build();

    assertThat(solved(problem)).containsExactly(at("chem", 0, 0, 0, "lab1"));
  }

  @Test
  void avoidsTheUndesiredSetsOfAClassGroupAndATeacher() {
    Teacher teacher =
        new Teacher(
            "T", "T", Set.of(), Set.of(), List.of(new UndesiredSet(Set.of(new Slot(0, 1)), 5)));
    StudentGroup group =
        new StudentGroup(
            "G",
            "G",
            20,
            Optional.empty(),
            Optional.empty(),
            List.of(new UndesiredSet(Set.of(new Slot(0, 0)), 100)));
    Problem problem =
        ProblemBuilder.problem()
            .grid(
                new TimeGrid(
                    List.of("Mon"),
                    List.of(
                        new Period("P1", false), new Period("P2", false), new Period("P3", false))))
            .teacher(teacher)
            .studentSet(group)
            .lesson("L", "T", "G", 1)
            .build();

    SolveResult result = new GreedySolver().solve(problem, new SolveOptions(Duration.ofSeconds(5)));

    assertThat(result.timetable().orElseThrow().assignments()).containsExactly(at("L", 0, 0, 2));
  }

  /** The first Day is cheapest in its first Period only. */
  private static ProblemBuilder twoSessions(TeacherLimit limit) {
    Set<Slot> laterOnMonday =
        Set.of(new Slot(0, 1), new Slot(0, 2), new Slot(0, 3), new Slot(0, 4), new Slot(0, 5));
    return problem()
        .teacher(
            new Teacher(
                "ana",
                "ana",
                Set.of(),
                Set.of(),
                List.of(new UndesiredSet(laterOnMonday, 5)),
                List.of(limit)))
        .classGroup("1A", 25)
        .lesson("math", "ana", "1A", 1, 1);
  }

  @Test
  void staysWithinASoftMaximumOfDaysWhenThatIsCheaper() {
    Problem problem = twoSessions(TeacherLimit.soft(TeacherLimit.Kind.DAYS, 1, 100)).build();

    assertThat(solved(problem)).containsExactly(at("math", 0, 0, 0), at("math", 1, 0, 1));
  }

  @Test
  void staysWithinAHardMaximumOfDays() {
    Problem problem = twoSessions(TeacherLimit.hard(TeacherLimit.Kind.DAYS, 1)).build();

    assertThat(solved(problem)).containsExactly(at("math", 0, 0, 0), at("math", 1, 0, 1));
  }

  @Test
  void movesToAnotherDayForASoftOrHardDailyMaximum() {
    for (TeacherLimit limit :
        List.of(
            TeacherLimit.soft(TeacherLimit.Kind.PERIODS_PER_DAY, 1, 100),
            TeacherLimit.hard(TeacherLimit.Kind.PERIODS_PER_DAY, 1))) {
      Problem problem =
          problem()
              .teacher(new Teacher("ana", "ana", Set.of(), Set.of(), List.of(), List.of(limit)))
              .classGroup("1A", 25)
              .lesson("math", "ana", "1A", 1, 1)
              .build();

      assertThat(solved(problem)).containsExactly(at("math", 0, 0, 0), at("math", 1, 1, 0));
    }
  }

  @Test
  void isUnknownWhenAHardLimitLeavesNoStart() {
    TeacherLimit noDays = TeacherLimit.hard(TeacherLimit.Kind.DAYS, 0);
    Problem problem =
        problem()
            .teacher(new Teacher("ana", "ana", Set.of(), Set.of(), List.of(), List.of(noDays)))
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1)
            .build();

    assertUnknown(solve(problem));
  }

  @Test
  void avoidsAnUndesiredSlot() {
    Problem problem =
        problem()
            .teacher(teacher("ana", Set.of(), Set.of(new Slot(0, 0))))
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1)
            .weights(0, 0, 1, 0)
            .build();

    assertThat(solved(problem)).containsExactly(at("math", 0, 0, 1));
  }

  @Test
  void avoidsASecondSessionOfALessonOnTheSameDay() {
    Problem problem =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1, 1)
            .weights(0, 1, 0, 0)
            .build();

    assertThat(solved(problem)).containsExactly(at("math", 0, 0, 0), at("math", 1, 1, 0));
  }

  @Test
  void spreadsTheSessionsAsASoftRuleAsks() {
    Problem problem =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1, 1)
            .softSpread("r", 5, List.of("math"), limit(0, 0, 0), limit(1, 1, 2))
            .build();

    // The first Session fills the minimum of day 2.
    assertThat(solved(problem)).containsExactly(at("math", 0, 2, 0), at("math", 1, 1, 0));
  }

  @Test
  void keepsAHardSpreadMaximum() {
    ProblemBuilder builder =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1, 1)
            .hardSpread("r", List.of("math"), limit(0, 0, 0), limit(0, 1, 1));

    assertThat(solved(builder.build())).containsExactly(at("math", 0, 1, 0), at("math", 1, 2, 0));
    assertUnknown(solve(builder.pin("math", 0, 0, 0).build()));
  }

  @Test
  void repairsAMissedHardSpreadMinimum() {
    Problem problem =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1)
            .hardSpread("r", List.of("math"), limit(1, 1, 4))
            .build();

    assertThat(solved(problem)).extracting(a -> a.start().day()).containsExactly(4);
  }

  @Test
  void avoidsAGap() {
    Problem problem =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1)
            .lesson("art", "ana", "1A", 1)
            .pin("art", 0, 0, 3)
            .weights(1, 0, 0, 0)
            .build();

    assertThat(solved(problem)).contains(at("math", 0, 0, 2));
  }

  @Test
  void keepsTheReferenceStartAndRoom() {
    Problem problem =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .room("lab1", 30, "lab")
            .room("lab2", 30, "lab")
            .lesson("chem", List.of("ana"), List.of("1A"), List.of(1), "lab")
            .reference(at("chem", 0, 4, 5, "lab2"))
            .weights(0, 0, 0, 1)
            .build();

    assertThat(solved(problem)).containsExactly(at("chem", 0, 4, 5, "lab2"));
  }

  @Test
  void isDeterministic() {
    Problem problem = RandomProblems.problem(7, 6, 4, 12);

    assertThat(solve(problem).timetable()).isPresent().isEqualTo(solve(problem).timetable());
  }

  @Test
  void isUnknownWhenASessionCannotBePlaced() {
    Problem problem =
        problem()
            .teacher(teacher("ana", allBut(new Slot(0, 0)), Set.of()))
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1, 1)
            .build();

    assertUnknown(solve(problem));
  }

  @Test
  void isUnknownWhenPinsClash() {
    ProblemBuilder builder =
        problem()
            .teacher("ana")
            .classGroup("1A", 25)
            .lesson("math", "ana", "1A", 1, 1)
            .pin("math", 0, 0, 0)
            .pin("math", 1, 0, 0);

    assertUnknown(solve(builder.build()));
  }

  @Test
  void isUnknownWhenTheTimeLimitIsExceeded() {
    Problem problem = RandomProblems.problem(7, 6, 4, 12);

    assertUnknown(new GreedySolver().solve(problem, new SolveOptions(Duration.ofNanos(1))));
  }

  @Test
  void everyFeasibleResultOnRandomProblemsPassesTheVerifier() {
    int feasible = 0;
    for (int seed = 0; seed < 300; seed++) {
      Problem problem = RandomProblems.problem(seed, 6, 4, 8 + seed % 25);
      if (solve(problem).status().hasTimetable()) {
        solved(problem);
        feasible++;
      }
    }
    assertThat(feasible).isGreaterThan(50);
  }

  @Test
  void solvesAReferenceSizedProblemWellWithinTheLimit() {
    Problem problem = RandomProblems.referenceSized(1);

    SolveResult result =
        new GreedySolver().solve(problem, new SolveOptions(Duration.ofSeconds(60)));

    System.out.printf(
        "reference-sized: %d lessons, %d periods, %s in %d ms%n",
        problem.lessons().size(),
        problem.sessions().stream().mapToInt(s -> s.length()).sum(),
        result.status(),
        result.elapsed().toMillis());
    assertThat(result.status()).isEqualTo(SolveStatus.FEASIBLE);
    assertThat(TimetableVerifier.verify(problem, result.timetable().orElseThrow()).violations())
        .isEmpty();
    assertThat(result.elapsed()).isLessThan(Duration.ofSeconds(10));
  }

  // Several Room types per Lesson

  private static ProblemBuilder gymAndCourt() {
    return problem()
        .teacher("T")
        .teacher("U")
        .classGroup("G", 20)
        .classGroup("H", 20)
        .room("court", 30, "court")
        .room("gym1", 30, "gym")
        .room("gym2", 30, "gym");
  }

  @Test
  void givesEveryRoleItsOwnRoom() {
    Problem problem =
        gymAndCourt()
            .lesson("L", List.of("T"), List.of("G"), List.of(1), List.of("gym", "gym"))
            .lesson("M", List.of("U"), List.of("H"), List.of(1), List.of("gym", "court"))
            .pin("L", 0, 0, 0)
            .pin("M", 0, 0, 0)
            .build();

    SolveResult result = solve(problem);

    // Both Gyms serve L, so M cannot start at the same time.
    assertThat(result.status()).isEqualTo(SolveStatus.UNKNOWN);
    assertThat(
            solved(
                gymAndCourt()
                    .lesson("L", List.of("T"), List.of("G"), List.of(1), List.of("gym", "gym"))
                    .lesson("M", List.of("U"), List.of("H"), List.of(1), List.of("gym", "court"))
                    .build()))
        .extracting(Assignment::roomIds)
        .containsExactly(List.of("gym1", "gym2"), List.of("gym1", "court"));
  }

  @Test
  void keepsTheReferenceRoomsAndThePinnedRoomOfARole() {
    Problem problem =
        gymAndCourt()
            .lesson("L", List.of("T"), List.of("G"), List.of(1), List.of("gym", "gym"))
            .lesson("M", List.of("U"), List.of("H"), List.of(1), List.of("gym", "court"))
            .pinRooms("M", 0, 1, 0, "gym2")
            .weights(0, 0, 0, 5)
            .reference(atRooms("L", 0, 0, 0, "gym2", "gym1"))
            .build();

    assertThat(solved(problem))
        .containsExactly(
            atRooms("L", 0, 0, 0, "gym2", "gym1"), atRooms("M", 0, 1, 0, "gym2", "court"));
  }
}
