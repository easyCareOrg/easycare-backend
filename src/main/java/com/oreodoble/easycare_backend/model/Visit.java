package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.VisitModality;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * External medical appointment or home visit by a social/health professional. Coordinators write;
 * every active member of the circle reads.
 */
@Entity
@Table(
    name = "visits",
    indexes = {
      @Index(name = "idx_visits_elderly_id", columnList = "elderly_id"),
      @Index(name = "idx_visits_visit_date", columnList = "visit_date")
    })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE visits SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class Visit extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @Column(name = "title", nullable = false, length = 200)
  private String title;

  /** Professional or specialty; optional. */
  @Column(name = "professional", length = 200)
  private String professional;

  @Enumerated(EnumType.STRING)
  @Column(name = "modality", nullable = false)
  private VisitModality modality;

  /** Civil calendar date in the care locale; not a UTC instant. */
  @Column(name = "visit_date", nullable = false)
  private LocalDate visitDate;

  /** Civil local time HH:mm. */
  @Column(name = "start_time", nullable = false)
  private LocalTime startTime;

  /** Civil local time HH:mm, strictly after {@link #startTime} (same day). */
  @Column(name = "end_time", nullable = false)
  private LocalTime endTime;

  /** Address; always "Domicilio habitual" for HOME visits. */
  @Column(name = "location", nullable = false, length = 300)
  private String location;

  /** Active circle member (family or caregiver) who accompanies or receives the professional. */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "attendee_id", nullable = false)
  private User attendee;

  @Column(name = "notes", length = 2000)
  private String notes;
}
