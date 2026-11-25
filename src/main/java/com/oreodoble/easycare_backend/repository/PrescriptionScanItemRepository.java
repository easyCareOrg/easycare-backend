package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.PrescriptionScanItem;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrescriptionScanItemRepository extends JpaRepository<PrescriptionScanItem, UUID> {

  List<PrescriptionScanItem> findAllByPrescriptionScanIdAndDeletedAtIsNull(UUID prescriptionScanId);

  @Modifying(flushAutomatically = true)
  @Query(
      """
      UPDATE PrescriptionScanItem i
      SET i.deletedAt = CURRENT_TIMESTAMP
      WHERE i.prescriptionScan.id = :scanId
        AND i.deletedAt IS NULL
      """)
  void softDeleteByPrescriptionScanId(@Param("scanId") UUID scanId);
}
