package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.AudioProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.AudioUrlType;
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
@Table(name = "handover_audios")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE handover_audios SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class HandoverAudio extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "caregiver_id", nullable = false)
  private User caregiver;

  @Column(name = "audio_url", nullable = false)
  private String audioUrl;

  @Enumerated(EnumType.STRING)
  @Column(name = "url_type", nullable = false, columnDefinition = "varchar(32) default 'REMOTE'")
  @Builder.Default
  private AudioUrlType urlType = AudioUrlType.REMOTE;

  @Enumerated(EnumType.STRING)
  @Column(
      name = "processing_status",
      nullable = false,
      columnDefinition = "varchar(32) default 'PENDING'")
  @Builder.Default
  private AudioProcessingStatus processingStatus = AudioProcessingStatus.PENDING;

  @Column(name = "transcription_text", columnDefinition = "TEXT")
  private String transcriptionText;

  @Column(name = "extracted_tags", columnDefinition = "TEXT")
  private String extractedTags;

  @Column(name = "recorded_at", nullable = false)
  private LocalDateTime recordedAt;
}
