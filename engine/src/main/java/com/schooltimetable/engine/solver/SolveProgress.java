package com.schooltimetable.engine.solver;

import java.time.Duration;

/**
 * The best complete Timetable so far of a running solve.
 *
 * @param objective its weighted S1–S4 sum; with changes first it may rise, as fewer changes win
 * @param solutions how many times the best has changed, counted from 1
 * @param elapsed time since the solve started
 */
public record SolveProgress(long objective, int solutions, Duration elapsed) {}
