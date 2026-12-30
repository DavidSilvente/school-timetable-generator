package com.schooltimetable.engine.verifier;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Room;
import com.schooltimetable.engine.model.RoomChoices;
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
   * @param roomIds the Rooms to move it with, by role: empty when invalid or when the Lesson
   *     requires none
   */
  public record Target(Slot start, boolean valid, List<String> roomIds) {

    /** A Target with at most one Room. */
    public Target(Slot start, boolean valid, Optional<String> roomId) {
      this(start, valid, roomId.stream().toList());
    }

    /** The Room of a Target with at most one. */
    public Optional<String> roomId() {
      if (roomIds.size() > 1) {
        throw new IllegalStateException("Target " + start + " has several Rooms");
      }
      return roomIds.stream().findFirst();
    }
  }

  private MoveTargets() {}

  /**
   * Every Slot of the grid, in order. A valid Target keeps the current Rooms that serve, else takes
   * the first Rooms of the Problem that do, the earlier roles first.
   */
  public static List<Target> of(Problem problem, Timetable timetable, SessionId id) {
    Session session =
        problem
            .session(id)
            .orElseThrow(() -> new IllegalArgumentException("Unknown session " + id));
    List<Assignment> others = new ArrayList<>(timetable.assignments());
    others.removeIf(a -> a.session().equals(id));
    List<List<String>> rooms = rooms(problem, timetable, session);

    List<Target> targets = new ArrayList<>();
    for (int day = 0; day < problem.timeGrid().dayCount(); day++) {
      for (int period = 0; period < problem.timeGrid().periodCount(); period++) {
        Slot start = new Slot(day, period);
        targets.add(
            rooms.stream()
                .filter(room -> isValid(problem, others, new Assignment(id, start, room)))
                .findFirst()
                .map(room -> new Target(start, true, room))
                .orElseGet(() -> new Target(start, false, List.of())));
      }
    }
    return targets;
  }

  /** The Rooms to try, in order of preference. */
  private static List<List<String>> rooms(Problem problem, Timetable timetable, Session session) {
    List<String> current =
        timetable.assignments().stream()
            .filter(a -> a.session().equals(session.id()))
            .findFirst()
            .map(Assignment::roomIds)
            .orElse(List.of());
    List<String> types = session.lesson().roomTypes();
    List<List<String>> byRole = new ArrayList<>();
    for (int role = 0; role < types.size(); role++) {
      String type = types.get(role);
      byRole.add(
          Stream.concat(
                  current.stream().skip(role).limit(1), problem.rooms().stream().map(Room::id))
              .distinct()
              .filter(id -> problem.room(id).map(Room::type).equals(Optional.of(type)))
              .toList());
    }
    return RoomChoices.distinct(byRole);
  }

  private static boolean isValid(Problem problem, List<Assignment> others, Assignment moved) {
    List<Assignment> assignments = new ArrayList<>(others);
    assignments.add(moved);
    return TimetableVerifier.verify(problem, new Timetable(assignments)).violations().stream()
        .noneMatch(v -> v.sessions().contains(moved.session()));
  }
}
