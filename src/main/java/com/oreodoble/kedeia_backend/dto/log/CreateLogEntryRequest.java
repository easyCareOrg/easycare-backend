package com.oreodoble.kedeia_backend.dto.log;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record CreateLogEntryRequest(
    @NotBlank String category,
    String notes,
    String rawAudioTranscript,
    @NotNull LocalDateTime recordedAt) {}
