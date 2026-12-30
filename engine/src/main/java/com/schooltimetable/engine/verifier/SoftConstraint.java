package com.schooltimetable.engine.verifier;

/** The Soft constraints of PRD §4, in S1–S6 order. */
public enum SoftConstraint {
  GAPS("S1"),
  SPREAD("S2"),
  UNDESIRED_SLOTS("S3"),
  CHANGES("S4"),
  TEACHER_MAX_DAYS("S5"),
  TEACHER_MAX_PERIODS("S6");

  private final String code;

  SoftConstraint(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }
}
