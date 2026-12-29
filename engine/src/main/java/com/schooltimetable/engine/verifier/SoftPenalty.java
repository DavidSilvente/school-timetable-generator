package com.schooltimetable.engine.verifier;

import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

/**
 * The cost of one Soft constraint for one entity, on one Day when the constraint is per Day. A
 * Session entity is named by {@code SessionId.toString()}.
 */
public record SoftPenalty(
    SoftConstraint constraint,
    EntityKind entityKind,
    String entityId,
    Optional<Integer> day,
    int count,
    long cost)
    implements Comparable<SoftPenalty> {

  private static final Comparator<SoftPenalty> ORDER =
      Comparator.comparing(SoftPenalty::constraint)
          .thenComparing(SoftPenalty::entityKind)
          .thenComparing(SoftPenalty::entityId)
          .thenComparing(
              p -> p.day().orElse(null), Comparator.nullsFirst(Comparator.naturalOrder()));

  public SoftPenalty {
    Objects.requireNonNull(constraint, "constraint");
    Objects.requireNonNull(entityKind, "entityKind");
    Objects.requireNonNull(entityId, "entityId");
    Objects.requireNonNull(day, "day");
  }

  @Override
  public int compareTo(SoftPenalty other) {
    return ORDER.compare(this, other);
  }
}
