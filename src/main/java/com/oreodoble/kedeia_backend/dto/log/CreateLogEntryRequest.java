package com.oreodoble.kedeia_backend.dto.log;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.UUID;

public record CreateLogEntryRequest(
    @NotNull UUID elderlyId,
    @NotNull UUID caregiverId,
    @NotBlank String category,
    String notes,
    String rawAudioTranscript,
    @NotNull LocalDateTime recordedAt) {}
