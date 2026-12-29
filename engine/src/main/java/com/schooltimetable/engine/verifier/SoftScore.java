package com.schooltimetable.engine.verifier;

import com.schooltimetable.engine.model.SessionId;
import java.util.List;
import java.util.Map;

/**
 * The Soft score breakdown: lower is better. {@code sessions} holds the Sessions that cause each
 * Penalty.
 */
public record SoftScore(List<SoftPenalty> penalties, Map<SoftPenalty, List<SessionId>> sessions) {
  public SoftScore {
    penalties = penalties.stream().sorted().toList();
    sessions = Map.copyOf(sessions);
  }

  public List<SessionId> sessionsOf(SoftPenalty penalty) {
    return sessions.getOrDefault(penalty, List.of());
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
