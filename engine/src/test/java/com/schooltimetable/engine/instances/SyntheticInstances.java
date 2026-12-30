package com.schooltimetable.engine.instances;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Lesson;
import com.schooltimetable.engine.model.Period;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.SimultaneousBlock;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Subject;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.model.TimeGrid;
import com.schooltimetable.engine.model.Timetable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Deterministic synthetic instances, feasible by construction (S6): Sessions are placed first, then
 * Teachers, their availability and the Rooms are chosen around the planted Timetable.
 *
 * <p>The composition of each {@link Size} is fixed; the seed only drives placement, sizes of Class
 * groups, Teachers and their availability.
 */
public final class SyntheticInstances {

  static final String LAB = "lab";
  static final String GYM = "gym";
  static final String COMPUTER_ROOM = "computer room";

  private static final int GROUPS_PER_LEVEL = 3;
  private static final int ELECTIVE_OPTIONS = 3;
  private static final List<String> SUBJECTS =
      List.of("Lengua", "Matemáticas", "Inglés", "Geografía e Historia", "Ciencias", "Música");

  /**
   * Besides the plain Lessons counted here by Session lengths, every Elective is a block of three
   * Lessons [1,1,1], spread over the levels, and every split is a lab Split group of two Lessons
   * [2].
   */
  public enum Size {
    SMALL(10, 2, 2, 3, 6, 3, 6, 12, 12, 12),
    MEDIUM(30, 4, 4, 6, 12, 6, 12, 24, 26, 26),
    REFERENCE(66, 7, 7, 8, 16, 8, 21, 30, 46, 67),
    /**
     * REFERENCE with twice the blocks and about 25% more periods per Teacher. The two labs hold 10
     * split Doubles wherever they land (every Day keeps room for two), so the extra blocks are
     * mostly Electives.
     */
    REFERENCE_HARD(66, 7, 20, 10, 16, 8, 21, 30, 46, 52);

    private final int teachers;
    private final int levels;
    private final int electives;
    private final int splits;
    private final int gymSingles;
    private final int computerDoubles;
    private final int doubleAndSingle;
    private final int threeSingles;
    private final int twoSingles;
    private final int oneSingle;

    Size(
        int teachers,
        int levels,
        int electives,
        int splits,
        int gymSingles,
        int computerDoubles,
        int doubleAndSingle,
        int threeSingles,
        int twoSingles,
        int oneSingle) {
      this.teachers = teachers;
      this.levels = levels;
      this.electives = electives;
      this.splits = splits;
      this.gymSingles = gymSingles;
      this.computerDoubles = computerDoubles;
      this.doubleAndSingle = doubleAndSingle;
      this.threeSingles = threeSingles;
      this.twoSingles = twoSingles;
      this.oneSingle = oneSingle;
    }
  }

  public record Instance(Problem problem, Timetable planted) {}

  private record Draft(
      String id, String subject, List<String> studentSets, Optional<String> room) {}

  /** Lessons placed together: a single Lesson, or all the Lessons of a Simultaneous block. */
  private record Unit(
      List<Draft> lessons, List<Integer> lengths, List<Integer> groups, boolean block) {}

  private final Size size;
  private final Random random;
  private final TimeGrid grid =
      new TimeGrid(
          List.of("Lunes", "Martes", "Miércoles", "Jueves", "Viernes"),
          IntStream.rangeClosed(1, 7).mapToObj(p -> new Period(p + ".ª", p == 3)).toList());
  private final List<Room> rooms =
      List.of(
          Room.of("lab-1", 18, LAB),
          Room.of("lab-2", 18, LAB),
          Room.of("gym", 35, GYM),
          Room.of("computers", 32, COMPUTER_ROOM));

  private final List<StudentGroup> studentSets = new ArrayList<>();
  private final List<Unit> units = new ArrayList<>();
  private int lessonCount;
  // Per Class group, so a group's Lessons cycle through the Subjects.
  private final Map<String, Integer> subjectTurns = new LinkedHashMap<>();

  private final Set<String> busy = new HashSet<>();
  private final Map<String, Set<Slot>> teaching = new LinkedHashMap<>();
  private final Map<String, Lesson> lessons = new LinkedHashMap<>();
  private final Map<SessionId, Assignment> planted = new LinkedHashMap<>();

  private SyntheticInstances(Size size, long seed) {
    this.size = size;
    this.random = new Random(seed);
  }

  public static Instance generate(Size size, long seed) {
    return new SyntheticInstances(size, seed).build();
  }

  private Instance build() {
    compose();
    for (int i = 1; i <= size.teachers; i++) {
      teaching.put("T%02d".formatted(i), new HashSet<>());
    }
    // Stable sort: Blocks first, then Double periods, as they have the fewest possible starts.
    units.stream()
        .sorted(
            Comparator.comparing((Unit u) -> !u.block())
                .thenComparing(u -> !u.lengths().contains(2)))
        .forEach(this::place);

    List<Teacher> teachers = teaching.entrySet().stream().map(this::teacher).toList();
    List<SimultaneousBlock> blocks = new ArrayList<>();
    for (Unit unit : units) {
      if (unit.block()) {
        blocks.add(
            new SimultaneousBlock(
                "B%02d".formatted(blocks.size() + 1),
                unit.lessons().stream().map(Draft::id).toList()));
      }
    }
    List<Lesson> ordered =
        lessons.values().stream().sorted(Comparator.comparing(Lesson::id)).toList();
    Problem problem =
        new Problem(
            grid,
            teachers,
            studentSets,
            rooms,
            ordered.stream().map(Lesson::subjectId).distinct().map(s -> new Subject(s, s)).toList(),
            ordered,
            blocks,
            List.of(),
            new SoftWeights(4, 3, 2, 1),
            Optional.empty());
    return new Instance(
        problem, new Timetable(problem.sessions().stream().map(s -> planted.get(s.id())).toList()));
  }

  private void compose() {
    int groupCount = size.levels * GROUPS_PER_LEVEL;
    List<String> groups = new ArrayList<>();
    for (int i = 0; i < groupCount; i++) {
      String id = "%d%c".formatted(i / GROUPS_PER_LEVEL + 1, 'A' + i % GROUPS_PER_LEVEL);
      groups.add(id);
      studentSets.add(StudentGroup.classGroup(id, 24 + random.nextInt(7)));
    }
    int[] load = new int[groupCount];

    for (int elective = 0; elective < size.electives; elective++) {
      int level = elective % size.levels;
      int round = elective / size.levels;
      // Each Elective of a level is its own Division.
      String division = round == 0 ? "optativa" : "optativa " + (round + 1);
      List<Integer> members = new ArrayList<>();
      for (int g = 0; g < GROUPS_PER_LEVEL; g++) {
        members.add(level * GROUPS_PER_LEVEL + g);
        load[level * GROUPS_PER_LEVEL + g] += 3;
      }
      List<Draft> options = new ArrayList<>();
      for (int i = 1; i <= ELECTIVE_OPTIONS; i++) {
        int option = round * ELECTIVE_OPTIONS + i;
        List<String> sets = new ArrayList<>();
        for (int g : members) {
          String id = groups.get(g) + "-opt" + option;
          int students = studentSets.get(g).size() / ELECTIVE_OPTIONS;
          studentSets.add(StudentGroup.subgroup(id, students, groups.get(g), division));
          sets.add(id);
        }
        options.add(draft("Optativa " + option, sets, Optional.empty()));
      }
      units.add(new Unit(options, List.of(1, 1, 1), members, true));
    }

    for (int split = 0; split < size.splits; split++) {
      // Spreads the splits over the levels before repeating one.
      int g = (split % size.levels) * GROUPS_PER_LEVEL + (split / size.levels) % GROUPS_PER_LEVEL;
      List<Draft> halves = new ArrayList<>();
      for (String half : List.of("A", "B")) {
        String id = groups.get(g) + "-lab" + half;
        int students = studentSets.get(g).size() / 2;
        studentSets.add(StudentGroup.subgroup(id, students, groups.get(g), "laboratorio"));
        halves.add(draft("Prácticas", List.of(id), Optional.of(LAB)));
      }
      units.add(new Unit(halves, List.of(2), List.of(g), true));
      load[g] += 2;
    }

    plain(size.computerDoubles, List.of(2), "Tecnología", COMPUTER_ROOM, groups, load);
    plain(size.doubleAndSingle, List.of(2, 1), null, null, groups, load);
    plain(size.threeSingles, List.of(1, 1, 1), null, null, groups, load);
    plain(size.twoSingles, List.of(1, 1), null, null, groups, load);
    plain(size.gymSingles, List.of(1), "Educación Física", GYM, groups, load);
    plain(size.oneSingle, List.of(1), null, null, groups, load);
  }

  /** Adds single-group Lessons, each to the least loaded Class group. */
  private void plain(
      int count,
      List<Integer> lengths,
      String subject,
      String roomType,
      List<String> groups,
      int[] load) {
    for (int i = 0; i < count; i++) {
      int g =
          IntStream.range(0, load.length)
              .boxed()
              .min(Comparator.comparingInt(x -> load[x]))
              .orElseThrow();
      load[g] += lengths.stream().mapToInt(Integer::intValue).sum();
      int turn = subjectTurns.merge(groups.get(g), 1, Integer::sum) - 1;
      Draft lesson =
          draft(
              subject != null ? subject : SUBJECTS.get(turn % SUBJECTS.size()),
              List.of(groups.get(g)),
              Optional.ofNullable(roomType));
      units.add(new Unit(List.of(lesson), lengths, List.of(g), false));
    }
  }

  private Draft draft(String subject, List<String> studentSetIds, Optional<String> roomType) {
    return new Draft("L%03d".formatted(++lessonCount), subject, studentSetIds, roomType);
  }

  private void place(Unit unit) {
    List<Slot> starts = new ArrayList<>();
    List<List<Optional<String>>> roomsBySession = new ArrayList<>();
    Set<Integer> usedDays = new HashSet<>();
    for (int length : unit.lengths()) {
      Slot start = chooseStart(unit, length, starts, usedDays);
      starts.add(start);
      usedDays.add(start.day());
      List<Optional<String>> held = freeRooms(unit, start, length).orElseThrow();
      roomsBySession.add(held);
      for (Slot slot : grid.occupied(start, length)) {
        unit.groups().forEach(g -> busy.add("group " + g + slot));
        held.forEach(room -> room.ifPresent(id -> busy.add("room " + id + slot)));
      }
    }

    for (int l = 0; l < unit.lessons().size(); l++) {
      Draft draft = unit.lessons().get(l);
      List<Slot> slots = new ArrayList<>();
      for (int s = 0; s < starts.size(); s++) {
        slots.addAll(grid.occupied(starts.get(s), unit.lengths().get(s)));
        SessionId id = new SessionId(draft.id(), s);
        planted.put(id, new Assignment(id, starts.get(s), roomsBySession.get(s).get(l)));
      }
      String teacher = leastLoadedTeacher(slots);
      teaching.get(teacher).addAll(slots);
      lessons.put(
          draft.id(),
          new Lesson(
              draft.id(),
              draft.subject(),
              List.of(teacher),
              draft.studentSets(),
              unit.lengths(),
              draft.room()));
    }
  }

  /**
   * A random start where the unit fits and enough Teachers stay free for all its Sessions, on a Day
   * it does not use yet when there is one.
   */
  private Slot chooseStart(Unit unit, int length, List<Slot> chosen, Set<Integer> usedDays) {
    List<Slot> taken = new ArrayList<>();
    for (int s = 0; s < chosen.size(); s++) {
      taken.addAll(grid.occupied(chosen.get(s), unit.lengths().get(s)));
    }
    List<Slot> candidates = new ArrayList<>();
    for (int day = 0; day < grid.dayCount(); day++) {
      for (int period = 0; period < grid.periodCount(); period++) {
        Slot start = new Slot(day, period);
        if (grid.fits(start, length)
            && grid.occupied(start, length).stream()
                .noneMatch(
                    s -> unit.groups().stream().anyMatch(g -> busy.contains("group " + g + s)))
            && freeRooms(unit, start, length).isPresent()
            && freeTeachers(taken, grid.occupied(start, length)).size() >= unit.lessons().size()) {
          candidates.add(start);
        }
      }
    }
    Collections.shuffle(candidates, random);
    return candidates.stream()
        .filter(s -> !usedDays.contains(s.day()))
        .findFirst()
        .orElseGet(() -> candidates.get(0));
  }

  /**
   * One distinct free Room per Lesson that requires a type, or empty if they cannot all have one.
   */
  private Optional<List<Optional<String>>> freeRooms(Unit unit, Slot start, int length) {
    List<Optional<String>> chosen = new ArrayList<>();
    for (Draft lesson : unit.lessons()) {
      if (lesson.room().isEmpty()) {
        chosen.add(Optional.empty());
        continue;
      }
      Optional<String> free =
          rooms.stream()
              .filter(r -> r.type().equals(lesson.room().get()))
              .map(Room::id)
              .filter(id -> !chosen.contains(Optional.of(id)))
              .filter(id ->
                  grid.occupied(start, length).stream()
                      .noneMatch(s -> busy.contains("room " + id + s)))
              .findFirst();
      if (free.isEmpty()) {
        return Optional.empty();
      }
      chosen.add(free);
    }
    return Optional.of(chosen);
  }

  private List<String> freeTeachers(List<Slot> first, List<Slot> second) {
    return teaching.keySet().stream()
        .filter(t ->
            Collections.disjoint(teaching.get(t), first)
                && Collections.disjoint(teaching.get(t), second))
        .toList();
  }

  private String leastLoadedTeacher(List<Slot> slots) {
    List<String> free = new ArrayList<>(freeTeachers(slots, List.of()));
    Collections.shuffle(free, random);
    return free.stream().min(Comparator.comparingInt(t -> teaching.get(t).size())).orElseThrow();
  }

  /** Unavailable 15–30 % of the Slots, never a planted one; 3–6 other Slots undesired. */
  private Teacher teacher(Map.Entry<String, Set<Slot>> entry) {
    List<Slot> free = new ArrayList<>();
    for (int day = 0; day < grid.dayCount(); day++) {
      for (int period = 0; period < grid.periodCount(); period++) {
        free.add(new Slot(day, period));
      }
    }
    int slots = free.size();
    free.removeAll(entry.getValue());
    Collections.shuffle(free, random);
    int min = (int) Math.ceil(slots * 0.15);
    int unavailable = min + random.nextInt((int) (slots * 0.30) - min + 1);
    Set<Slot> blocked = new HashSet<>(free.subList(0, unavailable));

    List<Slot> open = new ArrayList<>(free.subList(unavailable, free.size()));
    open.addAll(entry.getValue().stream().sorted().toList());
    Collections.shuffle(open, random);
    Set<Slot> undesired = new HashSet<>(open.subList(0, 3 + random.nextInt(4)));
    return new Teacher(entry.getKey(), entry.getKey(), blocked, undesired);
  }
}
