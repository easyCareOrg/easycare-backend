package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.CareShiftAssignmentType;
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
    name = "care_shifts",
    indexes = {
      @Index(name = "idx_care_shifts_elderly_id", columnList = "elderly_id"),
      @Index(name = "idx_care_shifts_caregiver_id", columnList = "caregiver_id")
    })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE care_shifts SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class CareShift extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "caregiver_id", nullable = false)
  private User caregiver;

  @Enumerated(EnumType.STRING)
  @Column(name = "assignment_type", nullable = false)
  private CareShiftAssignmentType assignmentType;

  /** Civil calendar date in the care locale; not a UTC instant. */
  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  /** Inclusive end for WEEKLY; must be null for ONCE. */
  @Column(name = "end_date")
  private LocalDate endDate;

  /** WEEKLY: ISO weekdays CSV "1,3,5" (1 = Monday … 7 = Sunday). Null for ONCE. */
  @Column(name = "week_days")
  private String weekDays;

  /** Civil local time HH:mm; not converted to UTC. */
  @Column(name = "start_time", nullable = false)
  private LocalTime startTime;

  /**
   * Civil local time HH:mm. When strictly before {@link #startTime}, the shift ends the next
   * calendar day.
   */
  @Column(name = "end_time", nullable = false)
  private LocalTime endTime;

  @Column(name = "notes", length = 2000)
  private String notes;
}
