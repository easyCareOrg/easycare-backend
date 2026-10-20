package com.oreodoble.kedeia_backend.dto.daily_task;

import com.oreodoble.kedeia_backend.model.enums.RoutineRecurrence;
import com.oreodoble.kedeia_backend.model.enums.TaskStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

public record DailyTaskResponse(
    UUID id,
    UUID elderlyId,
    UUID routineId,
    String routineTitle,
    String routineDescription,
    LocalTime scheduledTime,
    RoutineRecurrence recurrence,
    UUID caregiverId,
    String caregiverName,
    LocalDate scheduledDate,
    TaskStatus status,
    LocalDateTime completedAt,
    String notes) {}
