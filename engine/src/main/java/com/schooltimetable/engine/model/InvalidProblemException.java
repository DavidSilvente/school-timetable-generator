package com.schooltimetable.engine.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A rejected Problem: a stable code and its parameters for whoever explains it to the user, and an
 * English message for logs.
 */
public final class InvalidProblemException extends IllegalArgumentException {

  /** Why a Problem is rejected. The names are part of the API: do not rename them. */
  public enum Code {
    TIME_GRID_NO_DAYS(null),
    TIME_GRID_NO_PERIODS(null),
    /** The entity kind is a parameter, as it varies. */
    DUPLICATE_ID(null),
    TEACHER_SLOT_OUTSIDE_GRID("Teacher"),
    STUDENT_SET_SIZE_NOT_POSITIVE("Student set"),
    STUDENT_SET_UNKNOWN_PARENT("Student set"),
    STUDENT_SET_PARENT_IS_SUBGROUP("Student set"),
    STUDENT_SET_BLANK_DIVISION("Student set"),
    STUDENT_SET_LARGER_THAN_PARENT("Student set"),
    ROOM_CAPACITY_NOT_POSITIVE("Room"),
    ROOM_BLANK_TYPE("Room"),
    LESSON_UNKNOWN_SUBJECT("Lesson"),
    LESSON_NO_TEACHER("Lesson"),
    LESSON_UNKNOWN_TEACHER("Lesson"),
    LESSON_REPEATED_TEACHER("Lesson"),
    LESSON_NO_STUDENT_SET("Lesson"),
    LESSON_UNKNOWN_STUDENT_SET("Lesson"),
    LESSON_OVERLAPPING_STUDENT_SETS("Lesson"),
    LESSON_NO_SESSION("Lesson"),
    LESSON_INVALID_SESSION_LENGTH("Lesson"),
    LESSON_BLANK_ROOM_TYPE("Lesson"),
    BLOCK_TOO_FEW_LESSONS("Block"),
    BLOCK_UNKNOWN_LESSON("Block"),
    BLOCK_LESSON_IN_ANOTHER_BLOCK("Block"),
    BLOCK_SESSION_LENGTHS_DIFFER("Block"),
    PIN_UNKNOWN_SESSION("Pin"),
    PIN_DUPLICATE("Pin"),
    PIN_START_OUTSIDE_GRID("Pin"),
    PIN_UNKNOWN_ROOM("Pin"),
    PIN_ROOM_WITHOUT_ROOM_TYPE("Pin"),
    SPREAD_RULE_UNKNOWN_LESSON("Spread rule"),
    SPREAD_RULE_REPEATED_LESSON("Spread rule"),
    SPREAD_RULE_DAY_OUTSIDE_GRID("Spread rule"),
    UNKNOWN_STUDENT_SET(null),
    SOFT_WEIGHTS_NEGATIVE(null);

    private final String kind;

    Code(String kind) {
      this.kind = kind;
    }
  }

  private static final long serialVersionUID = 1L;

  private final Code code;

  @SuppressWarnings("serial") // Holds only Strings and Integers in a LinkedHashMap.
  private final Map<String, Object> params;

  /**
   * @param params alternating names and values, after the entity kind the code implies
   */
  InvalidProblemException(Code code, String message, Object... params) {
    super(message);
    this.code = code;
    Map<String, Object> named = new LinkedHashMap<>();
    if (code.kind != null) {
      named.put("kind", code.kind);
    }
    for (int i = 0; i < params.length; i += 2) {
      named.put((String) params[i], params[i + 1]);
    }
    this.params = named;
  }

  public Code code() {
    return code;
  }

  public Map<String, Object> params() {
    return Collections.unmodifiableMap(params);
  }
}
