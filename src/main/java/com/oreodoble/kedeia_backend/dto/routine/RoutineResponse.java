package com.oreodoble.kedeia_backend.dto.routine;

import com.oreodoble.kedeia_backend.model.enums.RoutineRecurrence;
import java.time.LocalTime;
import java.util.UUID;

public record RoutineResponse(
    UUID id,
    UUID elderlyId,
    String title,
    String description,
    RoutineRecurrence recurrence,
    LocalTime scheduledTime) {}
