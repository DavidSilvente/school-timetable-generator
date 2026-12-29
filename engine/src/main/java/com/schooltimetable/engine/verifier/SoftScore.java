package com.schooltimetable.engine.verifier;

import java.util.List;

/** The Soft score breakdown: lower is better. */
public record SoftScore(List<SoftPenalty> penalties) {
  public SoftScore {
    penalties = penalties.stream().sorted().toList();
  }

  public long total() {
    return penalties.stream().mapToLong(SoftPenalty::cost).sum();
  }

  public long total(SoftConstraint constraint) {
    return penalties.stream()
        .filter(p -> p.constraint() == constraint)
        .mapToLong(SoftPenalty::cost)
        .sum();
  }
}
