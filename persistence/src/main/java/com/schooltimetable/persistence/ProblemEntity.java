package com.schooltimetable.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A Problem stored as one document in the import format. */
@Entity
@Table(name = "problem")
public class ProblemEntity {

  @Id private UUID id;
  private String name;

  @JdbcTypeCode(SqlTypes.JSON)
  private String document;

  @Column(name = "created_at")
  private Instant createdAt;

  protected ProblemEntity() {}

  public ProblemEntity(UUID id, String name, String document, Instant createdAt) {
    this.id = id;
    this.name = name;
    this.document = document;
    this.createdAt = createdAt;
  }

  public UUID getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getDocument() {
    return document;
  }

  public void setDocument(String document) {
    this.document = document;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
