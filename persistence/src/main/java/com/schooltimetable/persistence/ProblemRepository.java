package com.schooltimetable.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProblemRepository extends JpaRepository<ProblemEntity, UUID> {

  List<ProblemEntity> findAllByOrderByCreatedAtDesc();
}
