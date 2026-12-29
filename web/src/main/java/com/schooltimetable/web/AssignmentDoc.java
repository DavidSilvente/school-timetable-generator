package com.schooltimetable.web;

import com.schooltimetable.engine.model.Assignment;
import com.schooltimetable.engine.model.SessionId;
import com.schooltimetable.engine.model.Slot;
import java.util.Optional;

/** One Assignment as stored and as returned by the API. */
record AssignmentDoc(String lessonId, int index, int day, int period, String roomId) {

  static AssignmentDoc of(Assignment a) {
    return new AssignmentDoc(
        a.session().lessonId(),
        a.session().index(),
        a.start().day(),
        a.start().period(),
        a.roomId().orElse(null));
  }

  SessionId session() {
    return new SessionId(lessonId, index);
  }

  Assignment toAssignment() {
    return new Assignment(session(), new Slot(day, period), Optional.ofNullable(roomId));
  }
}
