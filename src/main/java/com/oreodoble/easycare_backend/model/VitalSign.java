package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.VitalSignType;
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
@Table(name = "vital_signs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE vital_signs SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class VitalSign extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "caregiver_id", nullable = false)
  private User caregiver;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private VitalSignType type;

  @Column(name = "value_primary", nullable = false)
  private Float valuePrimary;

  @Column(name = "value_secondary")
  private Float valueSecondary;

  @Column(nullable = false)
  private String unit;

  @Column(name = "measured_at", nullable = false)
  private LocalDateTime measuredAt;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "custom_vital_type_id")
  private CustomVitalType customVitalType;

  @Column(name = "custom_name", length = 60)
  private String customName;
}
