package com.oreodoble.easycare_backend.dto.attachment;

import com.oreodoble.easycare_backend.model.enums.AttachmentEntryType;
import com.oreodoble.easycare_backend.model.enums.AttachmentUploadStatus;
import com.oreodoble.easycare_backend.model.enums.AttachmentUrlType;
import java.time.LocalDateTime;
import java.util.UUID;

public record LogbookAttachmentResponse(
    UUID id,
    UUID elderlyId,
    UUID caregiverId,
    AttachmentEntryType entryType,
    UUID entryId,
    String fileName,
    String mimeType,
    Long fileSize,
    String fileUrl,
    AttachmentUrlType urlType,
    AttachmentUploadStatus uploadStatus,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
