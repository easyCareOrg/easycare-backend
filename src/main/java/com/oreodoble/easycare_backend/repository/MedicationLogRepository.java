package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.MedicationLog;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MedicationLogRepository extends JpaRepository<MedicationLog, UUID> {

  @Query(
      """
      SELECT ml FROM MedicationLog ml
      JOIN FETCH ml.prescription p
      JOIN FETCH p.elderly
      JOIN FETCH p.medication
      LEFT JOIN FETCH ml.caregiver
      WHERE ml.id = :id
      """)
  Optional<MedicationLog> findDetailedById(@Param("id") UUID id);

  @Query(
      """
      SELECT ml FROM MedicationLog ml
      WHERE ml.prescription.id = :prescriptionId
        AND ml.scheduledTime = :scheduledTime
        AND ml.deletedAt IS NULL
      """)
  Optional<MedicationLog> findByPrescriptionIdAndScheduledTime(
      @Param("prescriptionId") UUID prescriptionId,
      @Param("scheduledTime") LocalDateTime scheduledTime);

  @Query(
      """
      SELECT ml.prescription.id, ml.scheduledTime FROM MedicationLog ml
      WHERE ml.prescription.id IN :prescriptionIds
        AND ml.scheduledTime >= :from
        AND ml.scheduledTime < :to
        AND ml.deletedAt IS NULL
      """)
  List<Object[]> findSlotsBetween(
      @Param("prescriptionIds") List<UUID> prescriptionIds,
      @Param("from") LocalDateTime from,
      @Param("to") LocalDateTime to);
}
