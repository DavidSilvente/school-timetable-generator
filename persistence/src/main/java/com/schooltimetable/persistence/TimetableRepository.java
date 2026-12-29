package com.schooltimetable.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TimetableRepository extends JpaRepository<TimetableEntity, UUID> {

  List<TimetableEntity> findByProblemIdOrderByCreatedAtDesc(UUID problemId);
}
