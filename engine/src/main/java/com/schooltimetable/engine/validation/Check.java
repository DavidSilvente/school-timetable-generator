package com.schooltimetable.engine.validation;

/** The checks run before solving; each is a necessary condition of H1–H10. In report order. */
public enum Check {
  TEACHER_OVERLOAD,
  CLASS_GROUP_OVERLOAD,
  TEACHER_DOUBLES,
  CLASS_GROUP_DOUBLES,
  ROOM_TYPE_MISSING,
  ROOM_CAPACITY_MISSING,
  ROOM_TYPE_OVERLOAD,
  SESSION_WITHOUT_START,
  BLOCK_WITHOUT_COMMON_START,
  PIN_UNAVAILABLE,
  PIN_DOES_NOT_FIT,
  PIN_ROOM_INVALID,
  PIN_CLASH
}
