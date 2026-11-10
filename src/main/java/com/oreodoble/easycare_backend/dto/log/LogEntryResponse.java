package com.oreodoble.easycare_backend.dto.log;

import java.time.LocalDateTime;
import java.util.UUID;

public record LogEntryResponse(
    UUID id,
    UUID elderlyId,
    UUID caregiverId,
    String category,
    String notes,
    String rawAudioTranscript,
    LocalDateTime recordedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
