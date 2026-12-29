package com.schooltimetable.engine.model;

import java.util.Objects;
import java.util.Set;

/** A person who teaches; Unavailable slots are hard (H5), Undesired slots soft (S3). */
public record Teacher(String id, String name, Set<Slot> unavailable, Set<Slot> undesired) {
  public Teacher {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    unavailable = Set.copyOf(Objects.requireNonNull(unavailable, "unavailable"));
    undesired = Set.copyOf(Objects.requireNonNull(undesired, "undesired"));
  }

  public static Teacher of(String id) {
    return new Teacher(id, id, Set.of(), Set.of());
  }
}
