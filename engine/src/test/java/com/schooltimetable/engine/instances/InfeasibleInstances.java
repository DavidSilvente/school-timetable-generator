package com.schooltimetable.engine.instances;

import com.schooltimetable.engine.instances.SyntheticInstances.Instance;
import com.schooltimetable.engine.instances.SyntheticInstances.Size;
import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Pin;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.verifier.HardConstraint;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Variants of the small instance, each made infeasible by one injected contradiction (S6). The
 * planted Timetable is that of the feasible base: it violates only the injected rule.
 */
public final class InfeasibleInstances {

  /**
   * @param injected the rule the planted Timetable now violates
   * @param lessonIds the Lessons of the conflict
   * @param teacherIds the Teachers of the conflict
   * @param blockId the Simultaneous block of the conflict, if any
   */
  public record Infeasible(
      Instance instance,
      HardConstraint injected,
      List<String> lessonIds,
      List<String> teacherIds,
      Optional<String> blockId) {}

  private InfeasibleInstances() {}

  /**
   * Two Lessons of one Teacher, for different Class groups, pinned at the same Slot. Minimal
   * conflict: both Pins and the Teacher clash rule (H1).
   */
  public static Infeasible pinClash(long seed) {
    Instance base = SyntheticInstances.generate(Size.SMALL, seed);
    Problem problem = base.problem();
    List<Lesson> candidates =
        problem.lessons().stream()
            .filter(l -> isPlain(problem, l) && l.roomType().isEmpty())
            .filter(l -> l.sessionLengths().get(0) == 1)
            .toList();
    for (Lesson first : candidates) {
      for (Lesson second : candidates) {
        if (first.teacherIds().equals(second.teacherIds())
            && !first.studentSetIds().equals(second.studentSetIds())) {
          Session a = first.sessions().get(0);
          Slot start = start(base, a);
          List<Pin> pins =
              List.of(
                  new Pin(a.id(), start, Optional.empty()),
                  new Pin(second.sessions().get(0).id(), start, Optional.empty()));
          return new Infeasible(
              new Instance(
                  copy(problem, problem.teachers(), problem.lessons(), pins), base.planted()),
              HardConstraint.PIN,
              List.of(first.id(), second.id()),
              first.teacherIds(),
              Optional.empty());
        }
      }
    }
    throw new IllegalStateException("No Teacher with plain Lessons in two Class groups");
  }

  /**
   * A lab Split group (one Double period) given two dedicated Teachers whose unavailability leaves
   * no double start common to both, although each keeps some. All other Lessons keep their planted
   * placement. Minimal conflict: the Block, both its Lessons and the unavailability of both
   * Teachers (H9, H5).
   */
  public static Infeasible blockWithoutCommonStart(long seed) {
    Instance base = SyntheticInstances.generate(Size.SMALL, seed);
    Problem problem = base.problem();
    SimultaneousBlock block =
        problem.blocks().stream()
            .filter(b -> lesson(problem, b, 0).sessionLengths().equals(List.of(2)))
            .findFirst()
            .orElseThrow();
    // The first keeps only the double start (5,6); the second loses it.
    List<Teacher> dedicated =
        List.of(
            unavailableAt(problem, "T-block-1", List.of(1, 4)),
            unavailableAt(problem, "T-block-2", List.of(5)));
    List<Lesson> lessons = new ArrayList<>(problem.lessons());
    for (int i = 0; i < dedicated.size(); i++) {
      Lesson lesson = lesson(problem, block, i);
      lessons.set(
          lessons.indexOf(lesson),
          new Lesson(
              lesson.id(),
              lesson.subjectId(),
              List.of(dedicated.get(i).id()),
              lesson.studentSetIds(),
              lesson.sessionLengths(),
              lesson.roomType()));
    }
    List<Teacher> teachers = new ArrayList<>(problem.teachers());
    teachers.addAll(dedicated);
    return new Infeasible(
        new Instance(copy(problem, teachers, lessons, List.of()), base.planted()),
        HardConstraint.TEACHER_UNAVAILABLE,
        block.lessonIds(),
        dedicated.stream().map(Teacher::id).toList(),
        Optional.of(block.id()));
  }

  private static Lesson lesson(Problem problem, SimultaneousBlock block, int index) {
    return problem.lesson(block.lessonIds().get(index)).orElseThrow();
  }

  private static Teacher unavailableAt(Problem problem, String id, List<Integer> periods) {
    List<Slot> slots = new ArrayList<>();
    for (int day = 0; day < problem.timeGrid().dayCount(); day++) {
      for (int period : periods) {
        slots.add(new Slot(day, period));
      }
    }
    return alsoUnavailable(Teacher.of(id), slots);
  }

  /**
   * A Teacher left with no two consecutive available Periods, so their Double period cannot be
   * placed, while their weekly load still fits in their available Slots: counting does not find it.
   * Minimal conflict: that Lesson's Double period and the Teacher's unavailability (H5, H10).
   */
  public static Infeasible teacherWithoutDoubleStart(long seed) {
    Instance base = SyntheticInstances.generate(Size.SMALL, seed);
    Problem problem = base.problem();
    TimeGrid grid = problem.timeGrid();
    // No Period left among these is followed by another without a Break between them.
    List<Slot> extra = new ArrayList<>();
    for (int day = 0; day < grid.dayCount(); day++) {
      for (int period : List.of(1, 4, 5)) {
        extra.add(new Slot(day, period));
      }
    }
    for (Lesson lesson : problem.lessons()) {
      if (!isPlain(problem, lesson) || !lesson.sessionLengths().contains(2)) {
        continue;
      }
      String teacherId = lesson.teacherIds().get(0);
      Teacher teacher = alsoUnavailable(problem.teacher(teacherId).orElseThrow(), extra);
      int available = grid.dayCount() * grid.periodCount() - teacher.unavailable().size();
      int load =
          problem.sessions().stream()
              .filter(s -> s.lesson().teacherIds().contains(teacherId))
              .mapToInt(Session::length)
              .sum();
      if (load <= available) {
        List<Teacher> teachers =
            problem.teachers().stream().map(t -> t.id().equals(teacherId) ? teacher : t).toList();
        return new Infeasible(
            new Instance(copy(problem, teachers, problem.lessons(), List.of()), base.planted()),
            HardConstraint.TEACHER_UNAVAILABLE,
            List.of(lesson.id()),
            List.of(teacherId),
            Optional.empty());
      }
    }
    throw new IllegalStateException("No Teacher whose load survives the extra unavailability");
  }

  /**
   * Plain Lessons made to require the computer room until its demand is one period above its
   * Room-Slots. Their Teachers lose all unavailability, so that only the Room is short. Minimal
   * conflict: the Room type requirement of all those Lessons and the Room clash rule (H7, H3).
   */
  public static Infeasible roomDemandAboveRoomSlots(long seed) {
    Instance base = SyntheticInstances.generate(Size.SMALL, seed);
    Problem problem = base.problem();
    String type = SyntheticInstances.COMPUTER_ROOM;
    long roomSlots =
        problem.rooms().stream().filter(r -> r.type().equals(type)).count()
            * problem.timeGrid().dayCount()
            * problem.timeGrid().periodCount();
    long missing =
        roomSlots
            + 1
            - problem.sessions().stream()
                .filter(s -> s.lesson().roomType().equals(Optional.of(type)))
                .mapToInt(Session::length)
                .sum();
    List<Lesson> lessons = new ArrayList<>();
    for (Lesson lesson : problem.lessons()) {
      int periods = lesson.sessionLengths().stream().mapToInt(Integer::intValue).sum();
      if (periods <= missing
          && isPlain(problem, lesson)
          && lesson.roomType().isEmpty()
          && !lesson.sessionLengths().contains(2)) {
        missing -= periods;
        lessons.add(
            new Lesson(
                lesson.id(),
                lesson.subjectId(),
                lesson.teacherIds(),
                lesson.studentSetIds(),
                lesson.sessionLengths(),
                Optional.of(type)));
      } else {
        lessons.add(lesson);
      }
    }
    if (missing != 0) {
      throw new IllegalStateException("Not enough plain Lessons to exceed the Room-Slots");
    }
    List<Lesson> demanding =
        lessons.stream().filter(l -> l.roomType().equals(Optional.of(type))).toList();
    Set<String> involved = new HashSet<>();
    demanding.forEach(l -> involved.addAll(l.teacherIds()));
    List<Teacher> teachers =
        problem.teachers().stream()
            .map(t ->
                involved.contains(t.id())
                    ? new Teacher(t.id(), t.name(), Set.of(), t.undesired())
                    : t)
            .toList();
    return new Infeasible(
        new Instance(copy(problem, teachers, lessons, List.of()), base.planted()),
        HardConstraint.ROOM_TYPE,
        demanding.stream().map(Lesson::id).toList(),
        involved.stream().sorted().toList(),
        Optional.empty());
  }

  private static boolean isPlain(Problem problem, Lesson lesson) {
    return problem.blockOf(lesson.id()).isEmpty();
  }

  private static Slot start(Instance instance, Session session) {
    return instance.planted().assignments().stream()
        .filter(a -> a.session().equals(session.id()))
        .map(Assignment::start)
        .findFirst()
        .orElseThrow();
  }

  private static Teacher alsoUnavailable(Teacher teacher, List<Slot> slots) {
    Set<Slot> unavailable = new HashSet<>(teacher.unavailable());
    unavailable.addAll(slots);
    return new Teacher(teacher.id(), teacher.name(), unavailable, teacher.undesired());
  }

  private static Problem copy(
      Problem p, List<Teacher> teachers, List<Lesson> lessons, List<Pin> pins) {
    return new Problem(
        p.timeGrid(),
        teachers,
        p.studentSets(),
        p.rooms(),
        p.subjects(),
        lessons,
        p.blocks(),
        pins,
        p.weights(),
        p.reference());
  }
}
