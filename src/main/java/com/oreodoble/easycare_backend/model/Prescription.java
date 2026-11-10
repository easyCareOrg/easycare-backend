package com.oreodoble.easycare_backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "prescriptions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE prescriptions SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class Prescription extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "medication_id", nullable = false)
  private Medication medication;

  @Column(name = "dose_amount", nullable = false, precision = 10, scale = 3)
  private BigDecimal doseAmount;

  @Column(name = "dose_unit", nullable = false)
  private String doseUnit;

  @Column(name = "frequency_hours", nullable = false)
  private Integer frequencyHours;

  @Column(name = "intake_time", nullable = false)
  private LocalTime intakeTime;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "end_date") // nullable for chronic
  private LocalDate endDate;

  @Column(length = 500)
  private String instructions;
}
