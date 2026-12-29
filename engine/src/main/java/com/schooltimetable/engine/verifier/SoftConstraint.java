package com.schooltimetable.engine.verifier;

/** The Soft constraints of PRD §4, in S1–S4 order. */
public enum SoftConstraint {
  GAPS("S1"),
  SPREAD("S2"),
  UNDESIRED_SLOTS("S3"),
  CHANGES("S4");

  private final String code;

  SoftConstraint(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }
}
