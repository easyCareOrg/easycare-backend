package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.enums.TaskStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyTaskRepository extends JpaRepository<DailyTask, UUID> {

  @Query(
      """
      SELECT t FROM DailyTask t
      LEFT JOIN FETCH t.routine
      LEFT JOIN FETCH t.caregiver
      JOIN FETCH t.elderly
      WHERE t.id = :id
      """)
  Optional<DailyTask> findDetailedById(@Param("id") UUID id);

  @Query(
      """
      SELECT t FROM DailyTask t
      JOIN FETCH t.routine r
      JOIN FETCH t.elderly
      LEFT JOIN FETCH t.caregiver
      WHERE t.status = :status
        AND t.scheduledDate BETWEEN :from AND :to
        AND r.isCritical = true
        AND r.scheduledTime IS NOT NULL
        AND t.deletedAt IS NULL
      """)
  List<DailyTask> findCriticalPendingBetween(
      @Param("status") TaskStatus status,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to);
}
