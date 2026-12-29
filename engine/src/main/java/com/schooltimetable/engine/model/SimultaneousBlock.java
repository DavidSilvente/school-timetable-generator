package com.schooltimetable.engine.model;

import java.util.List;
import java.util.Objects;

/** Lessons whose Sessions are taught at the same time: Split groups and Electives (H9). */
public record SimultaneousBlock(String id, List<String> lessonIds) {
  public SimultaneousBlock {
    Objects.requireNonNull(id, "id");
    lessonIds = List.copyOf(Objects.requireNonNull(lessonIds, "lessonIds"));
  }
}
