package com.oreodoble.kedeia_backend.dto.daily_task;

import com.oreodoble.kedeia_backend.model.enums.TaskStatus;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

public record UpdateDailyTaskRequest(
    UUID caregiverId,
    @NotNull(message = "La fecha programada es obligatoria") LocalDate scheduledDate,
    @NotNull(message = "El estado de la tarea es obligatorio") TaskStatus status,
    String notes) {}
