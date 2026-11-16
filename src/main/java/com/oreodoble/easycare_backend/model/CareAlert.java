package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.CareAlertPriority;
import com.oreodoble.easycare_backend.model.enums.CareAlertType;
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
@Table(name = "care_alerts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE care_alerts SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class CareAlert extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private CareAlertType type;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private CareAlertPriority priority;

  @Column(nullable = false)
  private String title;

  @Column(columnDefinition = "TEXT", nullable = false)
  private String body;

  @Column(columnDefinition = "TEXT")
  private String reason;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "caregiver_id")
  private User caregiver;

  @Column(name = "caregiver_display_name")
  private String caregiverDisplayName;

  @Column(name = "event_at", nullable = false)
  private LocalDateTime eventAt;

  @Column(name = "received_at", nullable = false)
  private LocalDateTime receivedAt;

  @Builder.Default
  @Column(name = "connectivity_uncertain", nullable = false)
  private Boolean connectivityUncertain = false;

  @Column(name = "source_table")
  private String sourceTable;

  @Column(name = "source_id")
  private java.util.UUID sourceId;

  @Column(name = "dedupe_key", nullable = false, unique = true)
  private String dedupeKey;
}
