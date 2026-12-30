package com.schooltimetable.engine.verifier;

import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One violation of a Hard constraint. What {@code resourceIds} and {@code slot} hold depends on the
 * constraint:
 *
 * <table>
 *   <caption>Fields per constraint</caption>
 *   <tr><th>Constraint<th>resourceIds<th>slot
 *   <tr><td>H1 Teacher clash<td>the Teacher<td>the shared Slot
 *   <tr><td>H2 Student clash<td>the Class group, the Subgroup, or the two Subgroups<td>the shared
 *       Slot
 *   <tr><td>H3 Room clash<td>the Room<td>the shared Slot
 *   <tr><td>H4 unknown Session<td>none<td>the Assignment's start
 *   <tr><td>H4 missing or duplicate<td>none<td>empty
 *   <tr><td>H5 Teacher unavailable<td>the Teacher<td>the occupied unavailable Slot
 *   <tr><td>H6 Room capacity<td>the Room<td>the assigned start
 *   <tr><td>H7 Room type<td>the assigned Room, if any<td>the assigned start
 *   <tr><td>H8 Pin<td>the Pin's Rooms, if any<td>the Pin's start (the assigned values are in the
 *       Timetable)
 *   <tr><td>H9 Block<td>the Block<td>empty
 *   <tr><td>H10 Session fit<td>none<td>the assigned start
 *   <tr><td>H11 Teacher max Days<td>the Teacher<td>empty
 *   <tr><td>H12 Teacher max Periods<td>the Teacher<td>the first busy Slot above the maximum
 *   <tr><td>H13 Spread rule<td>the rule; sessions are all the placed ones of its Lessons<td>empty
 * </table>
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
