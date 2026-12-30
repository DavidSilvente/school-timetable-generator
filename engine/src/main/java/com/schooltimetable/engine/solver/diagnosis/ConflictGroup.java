package com.schooltimetable.engine.solver.diagnosis;

import com.schooltimetable.engine.model.SessionId;
import java.util.Objects;
import java.util.OptionalInt;

/**
 * The hard constraints of one cause (formalization §5, "Diagnosis mode").
 *
 * @param entityId the Teacher, Lesson, Block, Class group, Room or spread rule of the cause; the
 *     Lesson of the Session for a Pin
 * @param sessionIndex the position of the pinned Session in its Lesson; present exactly for a Pin
 */
public record ConflictGroup(Kind kind, String entityId, OptionalInt sessionIndex) {

  public enum Kind {
    /** H5 for one Teacher. */
    TEACHER_AVAILABILITY,
    /** H4 for the Sessions of one Lesson. */
    LESSON_LOAD,
    /** H6 and H7 for the Sessions of one Lesson. */
    ROOM_REQUIREMENT,
    /** H8 for one Session. */
    PIN,
    /** H9 for one Simultaneous block. */
    BLOCK,
    /** H1 for one Teacher. */
    TEACHER_CLASHES,
    /** H2 for one Class group. */
    CLASS_GROUP_CLASHES,
    /** H3 for one Room. */
    ROOM_CLASHES,
    /** H11 for one Teacher. */
    TEACHER_MAX_DAYS,
    /** H12 for one Teacher. */
    TEACHER_MAX_PERIODS,
    /** H13 for one hard spread rule. */
    SPREAD_RULE
  }

  public ConflictGroup {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(entityId, "entityId");
    Objects.requireNonNull(sessionIndex, "sessionIndex");
    if (sessionIndex.isPresent() != (kind == Kind.PIN)) {
      throw new IllegalArgumentException("a session index is present exactly for a PIN: " + kind);
    }
  }

  /** A group of any kind but {@link Kind#PIN}. */
  public static ConflictGroup of(Kind kind, String entityId) {
    return new ConflictGroup(kind, entityId, OptionalInt.empty());
  }

  /** The Pin of one Session. */
  public static ConflictGroup pin(SessionId session) {
    return new ConflictGroup(Kind.PIN, session.lessonId(), OptionalInt.of(session.index()));
  }

  @Override
  public String toString() {
    return kind
        + "("
        + entityId
        + (sessionIndex.isPresent() ? "#" + sessionIndex.getAsInt() : "")
        + ")";
  }
}
