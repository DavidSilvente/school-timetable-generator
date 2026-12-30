package com.schooltimetable.engine.verifier;

import static com.schooltimetable.engine.ProblemBuilder.at;
import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.SpreadRule;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Subject;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TeacherLimit;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class VerifierPropertyTest {

  private static final int ORDER_CASES = 500;
  private static final int MAX_PERIODS = 8;
  private static final List<String> ROOM_TYPES = List.of("lab", "gym");

  @Test
  void reportDoesNotDependOnInputOrder() {
    Set<HardConstraint> violated = EnumSet.noneOf(HardConstraint.class);
    Set<SoftConstraint> penalised = EnumSet.noneOf(SoftConstraint.class);
    for (long seed = 0; seed < ORDER_CASES; seed++) {
      Random random = new Random(seed);
      Problem original = randomProblem(random);
      Timetable timetable = randomTimetable(random, original);

      Problem shuffled = shuffled(original, random);
      Timetable reordered = new Timetable(shuffled(timetable.assignments(), random));

      VerificationReport expected = TimetableVerifier.verify(original, timetable);
      assertThat(TimetableVerifier.verify(shuffled, reordered))
          .as("seed %d, lessons %s, %s", seed, original.lessons(), timetable)
          .isEqualTo(expected);
      expected.violations().forEach(v -> violated.add(v.constraint()));
      expected.softScore().penalties().forEach(p -> penalised.add(p.constraint()));
    }
    // Guards against a generator too weak to exercise the property.
    assertThat(violated).containsExactlyInAnyOrder(HardConstraint.values());
    assertThat(penalised).containsExactlyInAnyOrder(SoftConstraint.values());
  }

  @Test
  void gapCountBySpanAgreesWithIdleFlags() {
    for (int n = 1; n <= MAX_PERIODS; n++) {
      TimeGrid grid =
          new TimeGrid(
              List.of("Mon"),
              IntStream.range(0, n).mapToObj(p -> new Period("P" + p, false)).toList());
      for (int pattern = 0; pattern < 1 << n; pattern++) {
        boolean[] busy = new boolean[n];
        ProblemBuilder builder = problem().grid(grid).teacher("T").weights(1, 0, 0, 0);
        List<Assignment> assignments = new ArrayList<>();
        for (int q = 0; q < n; q++) {
          busy[q] = (pattern & 1 << q) != 0;
          if (busy[q]) {
            builder.classGroup("G" + q, 30).lesson("L" + q, "T", "G" + q, 1);
            assignments.add(at("L" + q, 0, 0, q));
          }
        }

        VerificationReport report =
            TimetableVerifier.verify(builder.build(), new Timetable(assignments));

        int reported =
            report.softScore().penalties().stream()
                .filter(p -> p.entityKind() == EntityKind.TEACHER)
                .mapToInt(SoftPenalty::count)
                .sum();
        assertThat(reported)
            .as("n %d, busy pattern %s (bit q = Period q)", n, Integer.toBinaryString(pattern))
            .isEqualTo(idleFlags(busy));
      }
    }
  }

  /** Σ_q ¬b_q ∧ before_q ∧ after_q (formalization §4, S1). */
  private static int idleFlags(boolean[] busy) {
    int gaps = 0;
    for (int q = 0; q < busy.length; q++) {
      boolean before = false;
      for (int earlier = 0; earlier < q; earlier++) {
        before |= busy[earlier];
      }
      boolean after = false;
      for (int later = q + 1; later < busy.length; later++) {
        after |= busy[later];
      }
      if (!busy[q] && before && after) {
        gaps++;
      }
    }
    return gaps;
  }

  private static Problem randomProblem(Random random) {
    TimeGrid grid =
        new TimeGrid(
            IntStream.range(0, 1 + random.nextInt(3)).mapToObj(d -> "D" + d).toList(),
            IntStream.range(0, 2 + random.nextInt(4))
                .mapToObj(p -> new Period("P" + p, random.nextInt(4) == 0))
                .toList());

    List<Teacher> teachers = new ArrayList<>();
    int teacherCount = 1 + random.nextInt(3);
    for (int t = 0; t < teacherCount; t++) {
      teachers.add(
          new Teacher(
              "T" + t,
              "T" + t,
              randomSlots(random, grid),
              randomSlots(random, grid),
              List.of(),
              randomLimits(random)));
    }

    List<StudentGroup> studentSets = new ArrayList<>();
    int groupCount = 1 + random.nextInt(2);
    for (int g = 0; g < groupCount; g++) {
      String group = "G" + g;
      studentSets.add(StudentGroup.classGroup(group, 30));
      int divisionCount = random.nextInt(3);
      for (int d = 0; d < divisionCount; d++) {
        for (int p = 0; p < 2; p++) {
          studentSets.add(StudentGroup.subgroup(group + "-D" + d + "-" + p, 15, group, "D" + d));
        }
      }
    }

    List<Room> rooms = new ArrayList<>();
    int roomCount = 1 + random.nextInt(3);
    for (int r = 0; r < roomCount; r++) {
      rooms.add(Room.of("R" + r, 10 + random.nextInt(60), pick(random, ROOM_TYPES)));
    }

    // A throwaway Problem holding only the Student sets, queried for the Overlap rule while
    // choosing audiences; the Problem under test is built separately below.
    Problem overlapOracle =
        new Problem(
            grid,
            List.of(),
            studentSets,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            SoftWeights.NONE,
            Optional.empty());

    List<Subject> subjects = List.of(new Subject("S0", "S0"), new Subject("S1", "S1"));
    List<Lesson> lessons = new ArrayList<>();
    int lessonCount = 1 + random.nextInt(6);
    for (int l = 0; l < lessonCount; l++) {
      List<String> taughtBy =
          shuffled(teachers, random).stream()
              .limit(1 + random.nextInt(2))
              .map(Teacher::id)
              .toList();
      List<String> attendedBy = new ArrayList<>();
      int wanted = 1 + random.nextInt(2);
      for (StudentGroup set : shuffled(studentSets, random)) {
        if (attendedBy.size() < wanted
            && attendedBy.stream().noneMatch(other -> overlapOracle.overlaps(other, set.id()))) {
          attendedBy.add(set.id());
        }
      }
      List<Integer> lengths =
          IntStream.range(0, 1 + random.nextInt(3)).mapToObj(i -> 1 + random.nextInt(2)).toList();
      lessons.add(
          new Lesson(
              "L" + l,
              pick(random, subjects).id(),
              taughtBy,
              attendedBy,
              lengths,
              random.nextBoolean() ? Optional.of(pick(random, ROOM_TYPES)) : Optional.empty()));
    }

    List<SimultaneousBlock> blocks = new ArrayList<>();
    Set<String> blocked = new HashSet<>();
    for (Lesson first : lessons) {
      for (Lesson second : lessons) {
        if (first.id().compareTo(second.id()) < 0
            && sortedLengths(first).equals(sortedLengths(second))
            && !blocked.contains(first.id())
            && !blocked.contains(second.id())
            && random.nextBoolean()) {
          blocked.add(first.id());
          blocked.add(second.id());
          blocks.add(new SimultaneousBlock("B" + blocks.size(), List.of(first.id(), second.id())));
        }
      }
    }

    List<Pin> pins = new ArrayList<>();
    List<Assignment> reference = new ArrayList<>();
    for (Lesson lesson : lessons) {
      for (Session session : lesson.sessions()) {
        if (random.nextInt(4) == 0) {
          pins.add(
              new Pin(
                  session.id(),
                  randomSlot(random, grid),
                  lesson.roomType().isPresent() && random.nextBoolean()
                      ? Optional.of(pick(random, rooms).id())
                      : Optional.empty()));
        }
        if (random.nextBoolean()) {
          reference.add(
              new Assignment(
                  session.id(), randomSlot(random, grid), randomRoom(random, lesson, rooms)));
        }
      }
    }

    return new Problem(
        grid,
        teachers,
        studentSets,
        rooms,
        subjects,
        lessons,
        blocks,
        pins,
        new SoftWeights(random.nextInt(3), random.nextInt(3), random.nextInt(3), random.nextInt(3)),
        Optional.of(new Timetable(reference)),
        spreadRules(lessons));
  }

  /** A hard and a soft rule over every Lesson, on the first Day. */
  private static List<SpreadRule> spreadRules(List<Lesson> lessons) {
    List<String> ids = lessons.stream().map(Lesson::id).toList();
    List<SpreadRule.Limit> limits = List.of(new SpreadRule.Limit(Set.of(0), 1, 1));
    return List.of(
        new SpreadRule("hard", ids, limits, OptionalInt.empty()),
        new SpreadRule("soft", ids, limits, OptionalInt.of(2)));
  }

  /** No duplicate Assignments; some Sessions are missing, clash, or start where they do not fit. */
  private static Timetable randomTimetable(Random random, Problem problem) {
    List<Assignment> assignments = new ArrayList<>();
    for (Session session : problem.sessions()) {
      if (random.nextInt(8) != 0) {
        assignments.add(
            new Assignment(
                session.id(),
                randomSlot(random, problem.timeGrid()),
                randomRoom(random, session.lesson(), problem.rooms())));
      }
    }
    return new Timetable(assignments);
  }

  private static Problem shuffled(Problem problem, Random random) {
    return new Problem(
        problem.timeGrid(),
        shuffled(problem.teachers(), random),
        shuffled(problem.studentSets(), random),
        shuffled(problem.rooms(), random),
        shuffled(problem.subjects(), random),
        shuffled(problem.lessons(), random),
        shuffled(problem.blocks(), random),
        shuffled(problem.pins(), random),
        problem.weights(),
        problem.reference(),
        shuffled(problem.spreadRules(), random));
  }

  private static List<TeacherLimit> randomLimits(Random random) {
    return IntStream.range(0, random.nextInt(3))
        .mapToObj(i -> {
          TeacherLimit.Kind kind =
              random.nextBoolean() ? TeacherLimit.Kind.DAYS : TeacherLimit.Kind.PERIODS_PER_DAY;
          int maximum = random.nextInt(3);
          return random.nextBoolean()
              ? TeacherLimit.hard(kind, maximum)
              : TeacherLimit.soft(kind, maximum, 1 + random.nextInt(5));
        })
        .toList();
  }

  private static <T> List<T> shuffled(List<T> items, Random random) {
    List<T> copy = new ArrayList<>(items);
    Collections.shuffle(copy, random);
    return copy;
  }

  private static <T> T pick(Random random, List<T> items) {
    return items.get(random.nextInt(items.size()));
  }

  private static Slot randomSlot(Random random, TimeGrid grid) {
    return new Slot(random.nextInt(grid.dayCount()), random.nextInt(grid.periodCount()));
  }

  private static Set<Slot> randomSlots(Random random, TimeGrid grid) {
    Set<Slot> slots = new HashSet<>();
    int count = random.nextInt(3);
    for (int i = 0; i < count; i++) {
      slots.add(randomSlot(random, grid));
    }
    return slots;
  }

  /** Usually a Room exactly when the Lesson requires one, sometimes the opposite. */
  private static Optional<String> randomRoom(Random random, Lesson lesson, List<Room> rooms) {
    boolean withRoom = lesson.roomType().isPresent() != (random.nextInt(8) == 0);
    return withRoom ? Optional.of(pick(random, rooms).id()) : Optional.empty();
  }

  private static List<Integer> sortedLengths(Lesson lesson) {
    return lesson.sessionLengths().stream().sorted().toList();
  }
}
