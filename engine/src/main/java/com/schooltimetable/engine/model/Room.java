package com.schooltimetable.engine.model;

import java.util.Objects;

/** A place with a capacity and exactly one Room type. */
public record Room(String id, String name, int capacity, String type) {
  public Room {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(type, "type");
  }

  public static Room of(String id, int capacity, String type) {
    return new Room(id, id, capacity, type);
  }
}
