package com.oreodoble.kedeia_backend.model;

import com.oreodoble.kedeia_backend.model.enums.MedicationLogStatus;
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
@Table(name = "medication_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE medication_logs SET deleted_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class MedicationLog extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "prescription_id", nullable = false)
  private Prescription prescription;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "caregiver_id", nullable = false)
  private User caregiver;

  @Column(name = "scheduled_time", nullable = false)
  private LocalDateTime scheduledTime;

  @Column(name = "administered_at")
  private LocalDateTime administeredAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private MedicationLogStatus status;

  @Column(name = "exception_reason")
  private String exceptionReason; // Mandatory if MISSED/REFUSED
}
