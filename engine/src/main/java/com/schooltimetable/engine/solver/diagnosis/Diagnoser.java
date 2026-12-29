package com.schooltimetable.engine.solver.diagnosis;

import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.solver.SolveOptions;

/** Diagnosis mode behind the engine's solver-free contract (ADR-0002). */
public interface Diagnoser {

  /** Diagnoses {@code problem}; the time limit covers the search and the shrinking together. */
  Diagnosis diagnose(Problem problem, SolveOptions options);
}
