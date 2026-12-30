package com.schooltimetable.engine.verifier;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.model.Timetable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Where one Session can be moved, the rest of the Timetable unchanged. */
public final class MoveTargets {

  /**
   * A possible start of the Session.
   *
   * @param valid whether the Verifier finds no violation involving the Session once moved there
   * @param roomId the Room to move it with: empty when invalid or when the Lesson requires none
   */
  public record Target(Slot start, boolean valid, Optional<String> roomId) {}

  private MoveTargets() {}

  /**
   * Every Slot of the grid, in order. A valid Target keeps the current Room if it serves, else
   * takes the first Room of the Problem that does.
   */
  public static List<Target> of(Problem problem, Timetable timetable, SessionId id) {
    Session session =
        problem
            .session(id)
            .orElseThrow(() -> new IllegalArgumentException("Unknown session " + id));
    List<Assignment> others = new ArrayList<>(timetable.assignments());
    others.removeIf(a -> a.session().equals(id));
    List<Optional<String>> rooms = rooms(problem, timetable, session);

    List<Target> targets = new ArrayList<>();
    for (int day = 0; day < problem.timeGrid().dayCount(); day++) {
      for (int period = 0; period < problem.timeGrid().periodCount(); period++) {
        Slot start = new Slot(day, period);
        targets.add(
            rooms.stream()
                .filter(room -> isValid(problem, others, new Assignment(id, start, room)))
                .findFirst()
                .map(room -> new Target(start, true, room))
                .orElseGet(() -> new Target(start, false, Optional.empty())));
      }
    }
    return targets;
  }

  /** The Rooms to try, in order of preference. */
  private static List<Optional<String>> rooms(
      Problem problem, Timetable timetable, Session session) {
    if (session.lesson().roomType().isEmpty()) {
      return List.of(Optional.empty());
    }
    Stream<String> current =
        timetable.assignments().stream()
            .filter(a -> a.session().equals(session.id()))
            .flatMap(a -> a.roomId().stream());
    return Stream.concat(current, problem.rooms().stream().map(Room::id))
        .distinct()
        .map(Optional::of)
        .toList();
  }

  private static boolean isValid(Problem problem, List<Assignment> others, Assignment moved) {
    List<Assignment> assignments = new ArrayList<>(others);
    assignments.add(moved);
    return TimetableVerifier.verify(problem, new Timetable(assignments)).violations().stream()
        .noneMatch(v -> v.sessions().contains(moved.session()));
  }
}
