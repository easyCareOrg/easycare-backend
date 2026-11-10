package com.oreodoble.easycare_backend.dto.prescription;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record CreatePrescriptionRequest(
    @NotNull UUID id,
    @NotNull UUID medicationId,
    @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 7, fraction = 3)
        BigDecimal doseAmount,
    @NotBlank @Size(max = 30) String doseUnit,
    @NotNull @Min(1) Integer frequencyHours,
    @NotNull LocalTime intakeTime,
    @NotNull LocalDate startDate,
    LocalDate endDate,
    @Size(max = 500) String instructions) {

  public CreatePrescriptionRequest {
    doseUnit = doseUnit == null ? null : doseUnit.trim();
    instructions = instructions == null || instructions.isBlank() ? null : instructions.trim();
  }

  @JsonIgnore
  @AssertTrue(message = "La fecha de fin no puede ser anterior a la fecha de inicio")
  public boolean isEndDateValid() {
    return endDate == null || startDate == null || !endDate.isBefore(startDate);
  }
}
