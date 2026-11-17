package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "handover_extractions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE handover_extractions SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class HandoverExtraction extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "handover_audio_id", nullable = false)
  private HandoverAudio handoverAudio;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @Enumerated(EnumType.STRING)
  @Column(name = "type", nullable = false, length = 32)
  private HandoverExtractionType type;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 32)
  @Builder.Default
  private HandoverExtractionStatus status = HandoverExtractionStatus.PENDING_REVIEW;

  @Column(name = "payload_json", columnDefinition = "TEXT", nullable = false)
  private String payloadJson;

  @Column(name = "matched_entity_id")
  private UUID matchedEntityId;

  @Column(name = "duplicate_of_id")
  private UUID duplicateOfId;

  @Column(name = "source_excerpt", columnDefinition = "TEXT")
  private String sourceExcerpt;

  @Column(name = "confidence")
  private Float confidence;
}
