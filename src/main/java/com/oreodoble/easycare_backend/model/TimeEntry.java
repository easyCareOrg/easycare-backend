package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.TimeEntryStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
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

/**
 * Registro de fichaje de entrada y salida de un cuidador para un adulto mayor. Almacena instantes
 * UTC exactos para preservar la duración real ante medianoches y cambios de hora. Nunca se borra
 * desde el flujo de aplicación.
 */
@Entity
@Table(
    name = "time_entries",
    indexes = {
      @Index(name = "idx_time_entries_elderly_id", columnList = "elderly_id"),
      @Index(name = "idx_time_entries_caregiver_id", columnList = "caregiver_id"),
      @Index(name = "idx_time_entries_status", columnList = "status")
    })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE time_entries SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class TimeEntry extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "caregiver_id", nullable = false)
  private User caregiver;

  /** Instante UTC de entrada del cuidador. */
  @Column(name = "clock_in_at", nullable = false)
  private LocalDateTime clockInAt;

  /** Instante UTC de salida del cuidador; null mientras el fichaje sigue OPEN. */
  @Column(name = "clock_out_at")
  private LocalDateTime clockOutAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false)
  private TimeEntryStatus status;

  @Column(name = "correction_reason", length = 500)
  private String correctionReason;

  /** Instante UTC en el que se regularizó un fichaje olvidado (>12h). */
  @Column(name = "corrected_at")
  private LocalDateTime correctedAt;
}
