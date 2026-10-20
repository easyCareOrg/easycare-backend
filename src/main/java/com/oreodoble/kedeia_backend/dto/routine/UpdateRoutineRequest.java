package com.oreodoble.kedeia_backend.dto.routine;

import com.oreodoble.kedeia_backend.model.enums.RoutineRecurrence;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.util.UUID;

public record UpdateRoutineRequest(
    @NotNull(message = "La persona mayor es obligatoria") UUID elderlyId,
    @NotBlank(message = "El nombre de la rutina es obligatorio") String title,
    String description,
    @NotNull(message = "La frecuencia es obligatoria") RoutineRecurrence recurrence,
    @NotNull(message = "El horario es obligatorio") LocalTime scheduledTime) {}
