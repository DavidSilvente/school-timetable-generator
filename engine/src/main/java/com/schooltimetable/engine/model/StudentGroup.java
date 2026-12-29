package com.schooltimetable.engine.model;

import java.util.Objects;
import java.util.Optional;

/**
 * A Student set: a Class group, or a Subgroup of one Class group inside one Division (ADR-0003).
 */
public record StudentGroup(
    String id, String name, int size, Optional<String> parentId, Optional<String> division) {

  public StudentGroup {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(parentId, "parentId");
    Objects.requireNonNull(division, "division");
  }

  public static StudentGroup classGroup(String id, int size) {
    return new StudentGroup(id, id, size, Optional.empty(), Optional.empty());
  }

  public static StudentGroup subgroup(String id, int size, String parentId, String division) {
    return new StudentGroup(id, id, size, Optional.of(parentId), Optional.of(division));
  }

  public boolean isClassGroup() {
    return parentId.isEmpty();
  }
}
