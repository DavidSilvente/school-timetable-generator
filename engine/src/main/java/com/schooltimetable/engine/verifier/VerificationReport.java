package com.schooltimetable.engine.verifier;

import java.util.List;
import java.util.Objects;

/**
 * Every Hard constraint violation and the Soft score of one Timetable, in a deterministic order.
 */
public record VerificationReport(List<HardViolation> violations, SoftScore softScore) {
  public VerificationReport {
    violations = violations.stream().sorted().toList();
    Objects.requireNonNull(softScore, "softScore");
  }

  public boolean isFeasible() {
    return violations.isEmpty();
  }
}
