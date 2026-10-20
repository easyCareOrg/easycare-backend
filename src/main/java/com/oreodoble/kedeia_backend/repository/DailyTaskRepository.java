package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.DailyTask;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyTaskRepository extends JpaRepository<DailyTask, UUID> {

  @EntityGraph(attributePaths = {"routine", "caregiver"})
  List<DailyTask> findAllByElderlyIdOrderByScheduledDateAsc(UUID elderlyId);

  @EntityGraph(attributePaths = {"routine", "caregiver"})
  List<DailyTask> findAllByElderlyIdAndScheduledDate(UUID elderlyId, LocalDate scheduledDate);

  Optional<DailyTask> findByIdAndElderlyFamilyCoordinatorId(UUID id, UUID familyCoordinatorId);

  boolean existsByRoutineIdAndScheduledDate(UUID routineId, LocalDate scheduledDate);

  boolean existsByRoutineIdAndScheduledDateAndIdNot(
      UUID routineId, LocalDate scheduledDate, UUID id);
}
