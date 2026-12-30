package com.schooltimetable.engine.model;

/** Non-negative integer weights of S1–S4; 0 disables a Soft constraint. */
public record SoftWeights(int gaps, int spread, int undesiredSlots, int changes) {

  public static final SoftWeights NONE = new SoftWeights(0, 0, 0, 0);

  public SoftWeights {
    if (gaps < 0 || spread < 0 || undesiredSlots < 0 || changes < 0) {
      throw new InvalidProblemException(
          InvalidProblemException.Code.SOFT_WEIGHTS_NEGATIVE,
          "Soft weights must be non-negative: gaps=%d spread=%d undesiredSlots=%d changes=%d"
              .formatted(gaps, spread, undesiredSlots, changes),
          "gaps",
          gaps,
          "spread",
          spread,
          "undesiredSlots",
          undesiredSlots,
          "changes",
          changes);
    }
  }
}
