package com.schooltimetable.engine.verifier;

import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One violation of a Hard constraint. {@code resourceIds} are the ids of the Teachers, Student
 * sets, Rooms or Simultaneous block involved, as the constraint dictates.
 */
public record HardViolation(
    HardConstraint constraint,
    List<SessionId> sessions,
    List<String> resourceIds,
    Optional<Slot> slot)
    implements Comparable<HardViolation> {

  private static final Comparator<HardViolation> ORDER =
      Comparator.comparing(HardViolation::constraint)
          .thenComparing(
              v -> v.slot().orElse(null), Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(HardViolation::sessions, HardViolation::compareLists)
          .thenComparing(HardViolation::resourceIds, HardViolation::compareLists);

  public HardViolation {
    Objects.requireNonNull(constraint, "constraint");
    sessions = sessions.stream().sorted().toList();
    resourceIds = resourceIds.stream().sorted().toList();
    Objects.requireNonNull(slot, "slot");
  }

  @Override
  public int compareTo(HardViolation other) {
    return ORDER.compare(this, other);
  }

  private static <T extends Comparable<? super T>> int compareLists(List<T> a, List<T> b) {
    for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
      int result = a.get(i).compareTo(b.get(i));
      if (result != 0) {
        return result;
      }
    }
    return Integer.compare(a.size(), b.size());
  }
}
