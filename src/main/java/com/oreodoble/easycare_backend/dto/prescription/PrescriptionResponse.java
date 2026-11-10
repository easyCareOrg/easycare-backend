package com.oreodoble.easycare_backend.dto.prescription;

import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record PrescriptionResponse(
    UUID id,
    UUID elderlyId,
    UUID medicationId,
    String medicationName,
    MedicationFormat medicationFormat,
    BigDecimal doseAmount,
    String doseUnit,
    Integer frequencyHours,
    LocalTime intakeTime,
    LocalDate startDate,
    LocalDate endDate,
    String instructions) {}
