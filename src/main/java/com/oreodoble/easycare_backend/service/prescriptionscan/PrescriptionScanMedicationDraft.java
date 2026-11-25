package com.oreodoble.easycare_backend.service.prescriptionscan;

import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Normalized medication draft extracted from a prescription scan image. */
public record PrescriptionScanMedicationDraft(
    String name,
    String activeIngredient,
    MedicationFormat format,
    BigDecimal doseAmount,
    String doseUnit,
    Integer frequencyHours,
    String intakeTime,
    LocalDate startDate,
    LocalDate endDate,
    String instructions,
    Float confidence,
    UUID matchedMedicationId,
    UUID matchedPrescriptionId,
    UUID duplicateOfId,
    boolean duplicate) {

  public PrescriptionScanMedicationDraft withMatch(
      UUID medicationId, UUID prescriptionId, UUID duplicateOf, boolean isDuplicate) {
    return new PrescriptionScanMedicationDraft(
        name,
        activeIngredient,
        format,
        doseAmount,
        doseUnit,
        frequencyHours,
        intakeTime,
        startDate,
        endDate,
        instructions,
        confidence,
        medicationId,
        prescriptionId,
        duplicateOf,
        isDuplicate);
  }
}
