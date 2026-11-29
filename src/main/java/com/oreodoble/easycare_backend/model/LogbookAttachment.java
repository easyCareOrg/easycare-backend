package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.AttachmentEntryType;
import com.oreodoble.easycare_backend.model.enums.AttachmentUploadStatus;
import com.oreodoble.easycare_backend.model.enums.AttachmentUrlType;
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
@Table(name = "logbook_attachments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE logbook_attachments SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class LogbookAttachment extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "caregiver_id", nullable = false)
  private User caregiver;

  @Enumerated(EnumType.STRING)
  @Column(name = "entry_type", nullable = false, length = 32)
  private AttachmentEntryType entryType;

  @Column(name = "entry_id", nullable = false)
  private UUID entryId;

  @Column(name = "file_name", nullable = false, length = 255)
  private String fileName;

  @Column(name = "mime_type", nullable = false, length = 100)
  private String mimeType;

  @Column(name = "file_size", nullable = false)
  private Long fileSize;

  @Column(name = "file_url", nullable = false, columnDefinition = "TEXT")
  private String fileUrl;

  @Enumerated(EnumType.STRING)
  @Column(name = "url_type", nullable = false, length = 16)
  @Builder.Default
  private AttachmentUrlType urlType = AttachmentUrlType.LOCAL;

  @Enumerated(EnumType.STRING)
  @Column(name = "upload_status", nullable = false, length = 16)
  @Builder.Default
  private AttachmentUploadStatus uploadStatus = AttachmentUploadStatus.PENDING;
}
