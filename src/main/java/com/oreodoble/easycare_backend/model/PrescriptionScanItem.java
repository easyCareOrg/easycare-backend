package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.PrescriptionScanItemStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "prescription_scan_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE prescription_scan_items SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class PrescriptionScanItem extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "prescription_scan_id", nullable = false)
  private PrescriptionScan prescriptionScan;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 32)
  @Builder.Default
  private PrescriptionScanItemStatus status = PrescriptionScanItemStatus.PENDING_REVIEW;

  @Column(name = "payload_json", columnDefinition = "TEXT", nullable = false)
  private String payloadJson;

  @Column(name = "matched_medication_id")
  private UUID matchedMedicationId;

  @Column(name = "matched_prescription_id")
  private UUID matchedPrescriptionId;

  @Column(name = "duplicate_of_id")
  private UUID duplicateOfId;

  @Column(name = "confidence")
  private Float confidence;
}
