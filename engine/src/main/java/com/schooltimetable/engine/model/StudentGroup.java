package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A Student set: a Class group, or a Subgroup of one Class group inside one Division (ADR-0003).
 * Only a Class group carries Undesired sets (S3).
 */
public record StudentGroup(
    String id,
    String name,
    int size,
    Optional<String> parentId,
    Optional<String> division,
    List<UndesiredSet> undesiredSets) {

  public StudentGroup {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(parentId, "parentId");
    Objects.requireNonNull(division, "division");
    undesiredSets = List.copyOf(Objects.requireNonNull(undesiredSets, "undesiredSets"));
    if (parentId.isPresent() && !undesiredSets.isEmpty()) {
      throw new IllegalArgumentException(
          "Subgroup " + id + ": only a Class group has Undesired sets");
    }
  }

  public StudentGroup(
      String id, String name, int size, Optional<String> parentId, Optional<String> division) {
    this(id, name, size, parentId, division, List.of());
  }

  public static StudentGroup classGroup(String id, int size) {
    return new StudentGroup(id, id, size, Optional.empty(), Optional.empty());
  }

  public static StudentGroup subgroup(String id, int size, String parentId, String division) {
    return new StudentGroup(id, id, size, Optional.of(parentId), Optional.of(division));
  }

  /** What attending in the Slot costs under S3. */
  public long undesiredWeight(Slot slot) {
    return UndesiredSet.weightAt(undesiredSets, slot);
  }

  public boolean isClassGroup() {
    return parentId.isEmpty();
  }
}
