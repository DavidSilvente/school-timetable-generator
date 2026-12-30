package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A person who teaches; Unavailable slots are hard (H5), Undesired slots soft (S3). The {@code
 * undesired} slots weigh {@link SoftWeights#undesiredSlots()}; each of the {@code undesiredSets}
 * carries its own weight. Each of the {@code limits} caps the busy Days or the busy Periods per
 * Day.
 */
public record Teacher(
    String id,
    String name,
    Set<Slot> unavailable,
    Set<Slot> undesired,
    List<UndesiredSet> undesiredSets,
    List<TeacherLimit> limits) {
  public Teacher {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    unavailable = Set.copyOf(Objects.requireNonNull(unavailable, "unavailable"));
    undesired = Set.copyOf(Objects.requireNonNull(undesired, "undesired"));
    undesiredSets = List.copyOf(Objects.requireNonNull(undesiredSets, "undesiredSets"));
    limits = List.copyOf(Objects.requireNonNull(limits, "limits"));
  }

  public Teacher(
      String id,
      String name,
      Set<Slot> unavailable,
      Set<Slot> undesired,
      List<UndesiredSet> undesiredSets) {
    this(id, name, unavailable, undesired, undesiredSets, List.of());
  }

  public Teacher(String id, String name, Set<Slot> unavailable, Set<Slot> undesired) {
    this(id, name, unavailable, undesired, List.of());
  }

  /** What teaching in the Slot costs under S3, {@code globalWeight} weighing {@code undesired}. */
  public long undesiredWeight(Slot slot, int globalWeight) {
    return (undesired.contains(slot) ? globalWeight : 0)
        + UndesiredSet.weightAt(undesiredSets, slot);
  }

  public static Teacher of(String id) {
    return new Teacher(id, id, Set.of(), Set.of());
  }
}
