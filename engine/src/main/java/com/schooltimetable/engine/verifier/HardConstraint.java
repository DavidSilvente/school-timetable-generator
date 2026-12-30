package com.schooltimetable.engine.verifier;

/** The Hard constraints of PRD §4, in H1–H13 order. */
public enum HardConstraint {
  TEACHER_CLASH("H1"),
  STUDENT_CLASH("H2"),
  ROOM_CLASH("H3"),
  SESSION_ASSIGNMENT("H4"),
  TEACHER_UNAVAILABLE("H5"),
  ROOM_CAPACITY("H6"),
  ROOM_TYPE("H7"),
  PIN("H8"),
  BLOCK_SIMULTANEITY("H9"),
  SESSION_FIT("H10"),
  TEACHER_MAX_DAYS("H11"),
  TEACHER_MAX_PERIODS("H12"),
  SPREAD_RULE("H13");

  private final String code;

  HardConstraint(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }
}
