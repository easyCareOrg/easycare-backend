package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.RoutineRecurrence;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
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
@Table(name = "routines")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE routines SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class Routine extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @Column(nullable = false)
  private String title;

  private String description;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private RoutineRecurrence recurrence;

  @Column(name = "scheduled_time")
  private LocalTime scheduledTime;

  /** When true, missing/skipped completion raises a family care alert. Null treated as false. */
  @Builder.Default
  @Column(name = "is_critical", columnDefinition = "boolean default false")
  private Boolean isCritical = false;

  // Recurrence data, same column names and formats as the mobile app (WatermelonDB).
  // Fields that do not apply to the recurrence are null. Nullable at DB level so
  // ddl-auto=update can add them to existing rows.

  /** CUSTOM: comma-separated dates "yyyy-MM-dd,yyyy-MM-dd". */
  @Column(name = "specific_dates", columnDefinition = "TEXT")
  private String specificDates;

  /** WEEKLY: comma-separated ISO weekdays "1,3,5" (1 = Monday ... 7 = Sunday). */
  @Column(name = "week_days")
  private String weekDays;

  /** MONTHLY: day of month 1-31; null when {@code isEndOfMonth}. */
  @Column(name = "month_day")
  private Integer monthDay;

  /** MONTHLY: last day of every month. */
  @Column(name = "is_end_of_month")
  private Boolean isEndOfMonth;

  /** DAILY / WEEKLY / MONTHLY: first day the routine applies. */
  @Column(name = "start_date")
  private LocalDate startDate;

  /** DAILY / WEEKLY / MONTHLY: last day the routine applies; null = no end. */
  @Column(name = "end_date")
  private LocalDate endDate;
}
