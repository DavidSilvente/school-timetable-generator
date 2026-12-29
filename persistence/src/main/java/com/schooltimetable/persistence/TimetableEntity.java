package com.schooltimetable.persistence;

import com.schooltimetable.engine.solver.SolveStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A Timetable stored as its Assignments. */
@Entity
@Table(name = "timetable")
public class TimetableEntity {

  @Id private UUID id;

  @Column(name = "problem_id")
  private UUID problemId;

  @Enumerated(EnumType.STRING)
  @Column(name = "solver_status")
  private SolveStatus solverStatus;

  @JdbcTypeCode(SqlTypes.JSON)
  private String assignments;

  @Column(name = "based_on")
  private UUID basedOn;

  private String name;

  @Column(name = "created_at")
  private Instant createdAt;

  protected TimetableEntity() {}

  public TimetableEntity(
      UUID id,
      UUID problemId,
      SolveStatus solverStatus,
      String assignments,
      UUID basedOn,
      String name,
      Instant createdAt) {
    this.id = id;
    this.problemId = problemId;
    this.solverStatus = solverStatus;
    this.assignments = assignments;
    this.basedOn = basedOn;
    this.name = name;
    this.createdAt = createdAt;
  }

  public UUID getId() {
    return id;
  }

  public UUID getProblemId() {
    return problemId;
  }

  public SolveStatus getSolverStatus() {
    return solverStatus;
  }

  public String getAssignments() {
    return assignments;
  }

  public void setAssignments(String assignments) {
    this.assignments = assignments;
  }

  public UUID getBasedOn() {
    return basedOn;
  }

  public String getName() {
    return name;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
