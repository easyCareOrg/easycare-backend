package com.oreodoble.easycare_backend.service.prescriptionscan;

import static org.assertj.core.api.Assertions.assertThat;

import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PrescriptionScanDeduperTest {

  private final PrescriptionScanDeduper deduper = new PrescriptionScanDeduper();

  @Test
  void marksDuplicateWhenNameDoseAndFrequencyMatchActivePrescription() {
    UUID medId = UUID.randomUUID();
    UUID rxId = UUID.randomUUID();

    Medication med = medication(medId, "Paracetamol");
    Prescription rx = prescription(rxId, med, new BigDecimal("1"), "comprimido", 8);

    PrescriptionScanMedicationDraft draft =
        new PrescriptionScanMedicationDraft(
            "paracetamol",
            null,
            MedicationFormat.PILL,
            new BigDecimal("1.0"),
            "Comprimido",
            8,
            null,
            LocalDate.now(),
            null,
            null,
            null,
            null,
            null,
            null,
            false);

    PrescriptionScanMedicationDraft result = deduper.apply(draft, List.of(med), List.of(rx));

    assertThat(result.duplicate()).isTrue();
    assertThat(result.matchedMedicationId()).isEqualTo(medId);
    assertThat(result.matchedPrescriptionId()).isEqualTo(rxId);
    assertThat(result.duplicateOfId()).isEqualTo(rxId);
  }

  @Test
  void matchesCatalogMedicationWithoutMarkingDuplicateWhenFrequencyDiffers() {
    UUID medId = UUID.randomUUID();
    Medication med = medication(medId, "Ibuprofeno");
    Prescription rx = prescription(UUID.randomUUID(), med, new BigDecimal("400"), "mg", 8);

    PrescriptionScanMedicationDraft draft =
        new PrescriptionScanMedicationDraft(
            "Ibuprofeno",
            null,
            MedicationFormat.PILL,
            new BigDecimal("400"),
            "mg",
            12,
            null,
            LocalDate.now(),
            null,
            null,
            null,
            null,
            null,
            null,
            false);

    PrescriptionScanMedicationDraft result = deduper.apply(draft, List.of(med), List.of(rx));

    assertThat(result.duplicate()).isFalse();
    assertThat(result.matchedMedicationId()).isEqualTo(medId);
    assertThat(result.matchedPrescriptionId()).isNull();
  }

  private static Medication medication(UUID id, String name) {
    Medication med =
        Medication.builder()
            .elderly(new Elderly())
            .name(name)
            .format(MedicationFormat.PILL)
            .build();
    med.setId(id);
    return med;
  }

  private static Prescription prescription(
      UUID id, Medication med, BigDecimal amount, String unit, int frequencyHours) {
    Prescription rx =
        Prescription.builder()
            .elderly(new Elderly())
            .medication(med)
            .doseAmount(amount)
            .doseUnit(unit)
            .frequencyHours(frequencyHours)
            .intakeTime(LocalTime.of(8, 0))
            .startDate(LocalDate.now())
            .build();
    rx.setId(id);
    return rx;
  }
}
