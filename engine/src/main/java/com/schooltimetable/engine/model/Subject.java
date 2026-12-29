package com.schooltimetable.engine.model;

import java.util.Objects;

/** What is taught. A label: requirements live in Lessons. */
public record Subject(String id, String name) {
  public Subject {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
  }
}
