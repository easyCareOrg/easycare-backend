package com.oreodoble.easycare_backend.dto.handover;

import com.oreodoble.easycare_backend.model.enums.AudioProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.AudioUrlType;
import java.time.LocalDateTime;
import java.util.UUID;

public record HandoverAudioResponse(
    UUID id,
    UUID elderlyId,
    UUID caregiverId,
    String audioUrl,
    AudioUrlType urlType,
    AudioProcessingStatus processingStatus,
    String transcriptionText,
    String summaryText,
    String extractedTags,
    LocalDateTime recordedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
