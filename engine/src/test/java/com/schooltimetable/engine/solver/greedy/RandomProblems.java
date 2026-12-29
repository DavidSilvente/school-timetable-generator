package com.schooltimetable.engine.solver.greedy;

import static com.schooltimetable.engine.ProblemBuilder.at;

import com.schooltimetable.engine.ProblemBuilder;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

/** Seeded random Problems with blocks, Room types, availability, Pins and a Reference. */
final class RandomProblems {

  private RandomProblems() {}

  static Problem problem(long seed, int teachers, int groups, int lessons) {
    Random random = new Random(seed);
    ProblemBuilder builder = ProblemBuilder.problem().weights(3, 2, 1, 1);
    for (int t = 0; t < teachers; t++) {
      builder.teacher(
          new Teacher("t" + t, "t" + t, slots(random, 5, 6, 3), slots(random, 5, 6, 4)));
    }
    for (int g = 0; g < groups; g++) {
      builder
          .classGroup("g" + g, 20)
          .subgroup("g" + g + "a", 10, "g" + g, "language")
          .subgroup("g" + g + "b", 10, "g" + g, "language")
          .subgroup("g" + g + "c", 10, "g" + g, "lab");
    }
    builder.room("r0", 20, "lab").room("r1", 10, "lab");
    for (int i = 0; i < lessons; i++) {
      String group = "g" + random.nextInt(groups);
      String teacher = "t" + random.nextInt(teachers);
      List<Integer> lengths = random.nextBoolean() ? List.of(1, 1) : List.of(2, 1);
      switch (random.nextInt(6)) {
        case 0 ->
            builder
                .lesson("l" + i + "a", teacher, group + "a", lengths.toArray(Integer[]::new))
                .lesson(
                    "l" + i + "b",
                    "t" + random.nextInt(teachers),
                    group + "b",
                    lengths.toArray(Integer[]::new))
                .block("b" + i, "l" + i + "a", "l" + i + "b");
        case 1 ->
            builder.lesson(
                "l" + i,
                List.of(teacher),
                List.of(group + (random.nextBoolean() ? "" : "c")),
                lengths,
                "lab");
        default -> builder.lesson("l" + i, teacher, group, lengths.toArray(Integer[]::new));
      }
      if (i == 0) {
        String id = builder.build().lessons().get(0).id();
        Slot start = new Slot(random.nextInt(5), 0);
        builder.pin(id, 0, start.day(), start.period()).reference(at(id, 1, 4, 5));
      }
    }
    return builder.build();
  }

  /** 35 Slots, 66 Teachers, 4 Rooms, 21 Class groups, 225 Lessons, about 440 Session periods. */
  static Problem referenceSized(long seed) {
    Random random = new Random(seed);
    ProblemBuilder builder =
        ProblemBuilder.problem()
            .grid(
                new TimeGrid(
                    List.of("Mon", "Tue", "Wed", "Thu", "Fri"),
                    IntStream.rangeClosed(1, 7)
                        .mapToObj(p -> new Period("P" + p, p == 3))
                        .toList()))
            .weights(3, 2, 1, 1);
    for (int t = 0; t < 66; t++) {
      builder.teacher(
          new Teacher("t" + t, "t" + t, slots(random, 5, 7, 4), slots(random, 5, 7, 4)));
    }
    for (int g = 0; g < 21; g++) {
      builder.classGroup("g" + g, 25);
    }
    for (int r = 0; r < 4; r++) {
      builder.room("r" + r, 30, "lab");
    }
    for (int i = 0; i < 225; i++) {
      Integer[] lengths = i < 209 ? new Integer[] {1, 1} : new Integer[] {2};
      if (i >= 214) {
        lengths = new Integer[] {1};
      }
      if (i % 15 == 0) {
        builder.lesson(
            "l" + i, List.of("t" + i % 66), List.of("g" + i % 21), List.of(lengths), "lab");
      } else {
        builder.lesson("l" + i, "t" + i % 66, "g" + i % 21, lengths);
      }
    }
    return builder.build();
  }

  private static Set<Slot> slots(Random random, int days, int periods, int count) {
    Set<Slot> slots = new HashSet<>();
    for (int i = 0; i < count; i++) {
      slots.add(new Slot(random.nextInt(days), random.nextInt(periods)));
    }
    return slots;
  }
}
