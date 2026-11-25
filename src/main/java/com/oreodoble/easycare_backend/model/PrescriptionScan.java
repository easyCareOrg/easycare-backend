package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.PrescriptionScanFailureCode;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanUrlType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "prescription_scans")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE prescription_scans SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class PrescriptionScan extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "coordinator_id", nullable = false)
  private User coordinator;

  @Column(name = "image_url", nullable = false)
  private String imageUrl;

  @Enumerated(EnumType.STRING)
  @Column(name = "url_type", nullable = false, length = 32)
  @Builder.Default
  private PrescriptionScanUrlType urlType = PrescriptionScanUrlType.REMOTE;

  @Enumerated(EnumType.STRING)
  @Column(name = "processing_status", nullable = false, length = 32)
  @Builder.Default
  private PrescriptionScanProcessingStatus processingStatus =
      PrescriptionScanProcessingStatus.PENDING;

  @Enumerated(EnumType.STRING)
  @Column(name = "failure_code", length = 32)
  private PrescriptionScanFailureCode failureCode;

  @Column(name = "failure_message", columnDefinition = "TEXT")
  private String failureMessage;

  @Column(name = "scanned_at", nullable = false)
  private LocalDateTime scannedAt;
}
