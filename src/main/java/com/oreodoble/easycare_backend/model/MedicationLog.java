package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.MedicationLogStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(
    name = "medication_logs",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_medication_logs_prescription_scheduled",
            columnNames = {"prescription_id", "scheduled_time"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE medication_logs SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class MedicationLog extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "prescription_id", nullable = false)
  private Prescription prescription;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "medication_id", nullable = false)
  private Medication medication;

  // Copia de la pauta en el momento del registro: editarla después no altera el histórico
  @Column(name = "dose_amount", nullable = false, precision = 10, scale = 3)
  private BigDecimal doseAmount;

  @Column(name = "dose_unit", nullable = false)
  private String doseUnit;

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
  private String exceptionReason; // Obligatorio si NOT_ADMINISTERED

  @PrePersist
  void copyFromPrescription() {
    if (prescription == null) {
      return;
    }
    if (elderly == null) {
      elderly = prescription.getElderly();
    }
    if (medication == null) {
      medication = prescription.getMedication();
    }
    if (doseAmount == null) {
      doseAmount = prescription.getDoseAmount();
    }
    if (doseUnit == null) {
      doseUnit = prescription.getDoseUnit();
    }
  }
}
