package com.oreodoble.kedeia_backend.dto.daily_task;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

public record CreateDailyTaskRequest(
    @NotNull(message = "La persona mayor es obligatoria") UUID elderlyId,
    @NotNull(message = "La rutina es obligatoria") UUID routineId,
    UUID caregiverId,
    @NotNull(message = "La fecha programada es obligatoria") LocalDate scheduledDate,
    String notes) {}
