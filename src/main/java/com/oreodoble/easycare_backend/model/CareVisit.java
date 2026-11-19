package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.VisitCompanionType;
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

@Entity
@Table(
    name = "care_visits",
    indexes = {@Index(name = "idx_care_visits_elderly_id", columnList = "elderly_id")})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE care_visits SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class CareVisit extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  /** Civil calendar date in the care locale; not a UTC instant. */
  @Column(name = "visit_date", nullable = false)
  private LocalDate visitDate;

  /** Civil local time HH:mm; not converted to UTC. */
  @Column(name = "start_time", nullable = false)
  private LocalTime startTime;

  /** Civil local time HH:mm; must be after {@link #startTime} on the same day. */
  @Column(name = "end_time", nullable = false)
  private LocalTime endTime;

  @Column(name = "title", nullable = false, length = 200)
  private String title;

  @Column(name = "professional_name", length = 200)
  private String professionalName;

  @Column(name = "specialty", length = 200)
  private String specialty;

  @Enumerated(EnumType.STRING)
  @Column(name = "modality", nullable = false)
  private VisitModality modality;

  @Column(name = "location", nullable = false, length = 500)
  private String location;

  @Enumerated(EnumType.STRING)
  @Column(name = "companion_type", nullable = false)
  private VisitCompanionType companionType;

  @Column(name = "preparation_notes", length = 2000)
  private String preparationNotes;
}
