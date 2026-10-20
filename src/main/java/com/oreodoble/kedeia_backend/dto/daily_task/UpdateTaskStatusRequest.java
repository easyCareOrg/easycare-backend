package com.oreodoble.kedeia_backend.dto.daily_task;

import com.oreodoble.kedeia_backend.model.enums.TaskStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateTaskStatusRequest(
    @NotNull(message = "El estado de la tarea es obligatorio") TaskStatus status, String notes) {}
