package com.oreodoble.easycare_backend.dto.familychat;

import java.time.LocalDateTime;
import java.util.UUID;

public record FamilyMessageMediaResponse(
    UUID id,
    UUID elderlyId,
    UUID senderId,
    String body,
    String contentType,
    String mediaUrl,
    String mediaUrlType,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
