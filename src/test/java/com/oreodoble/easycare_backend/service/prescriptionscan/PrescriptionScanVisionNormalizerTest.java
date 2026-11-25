package com.oreodoble.easycare_backend.service.prescriptionscan;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PrescriptionScanVisionNormalizerTest {

  private PrescriptionScanVisionNormalizer normalizer;

  @BeforeEach
  void setUp() {
    normalizer = new PrescriptionScanVisionNormalizer(new ObjectMapper());
  }

  @Test
  void parseMedications_mapsKnownFieldsAndDefaultsStartDate() {
    String json =
        """
        {
          "medications": [
            {
              "name": "Paracetamol",
              "format": "comprimido",
              "doseAmount": 1,
              "doseUnit": "comprimido",
              "frequencyHours": 8,
              "intakeTime": null,
              "startDate": null,
              "endDate": "2026-12-31",
              "via": "oral",
              "instructions": "Con comida"
            }
          ]
        }
        """;

    List<PrescriptionScanMedicationDraft> drafts = normalizer.parseMedications(json);

    assertThat(drafts).hasSize(1);
    PrescriptionScanMedicationDraft d = drafts.getFirst();
    assertThat(d.name()).isEqualTo("Paracetamol");
    assertThat(d.format()).isEqualTo(MedicationFormat.PILL);
    assertThat(d.doseAmount()).isEqualByComparingTo(BigDecimal.ONE);
    assertThat(d.doseUnit()).isEqualTo("comprimido");
    assertThat(d.frequencyHours()).isEqualTo(8);
    assertThat(d.intakeTime()).isNull();
    assertThat(d.startDate()).isEqualTo(LocalDate.now(ZoneId.of("Europe/Madrid")));
    assertThat(d.endDate()).isEqualTo(LocalDate.of(2026, 12, 31));
    assertThat(d.instructions()).contains("Con comida").contains("Vía: oral");
  }

  @Test
  void parseMedications_emptyArray_returnsEmpty() {
    assertThat(normalizer.parseMedications("{\"medications\":[]}")).isEmpty();
  }

  @Test
  void parseMedications_skipsRowsWithoutName() {
    String json =
        """
        {
          "medications": [
            { "name": null, "doseAmount": 10, "doseUnit": "mg" },
            { "name": "Ibuprofeno", "doseAmount": 400, "doseUnit": "mg", "frequencyHours": 12 }
          ]
        }
        """;
    List<PrescriptionScanMedicationDraft> drafts = normalizer.parseMedications(json);
    assertThat(drafts).hasSize(1);
    assertThat(drafts.getFirst().name()).isEqualTo("Ibuprofeno");
  }

  @Test
  void parseMedications_treatsNoDetectadoAsNull() {
    String json =
        """
        {
          "medications": [
            {
              "name": "Omeprazol",
              "format": "No detectado",
              "doseAmount": null,
              "doseUnit": "n/a",
              "frequencyHours": null,
              "intakeTime": "unknown"
            }
          ]
        }
        """;
    PrescriptionScanMedicationDraft d = normalizer.parseMedications(json).getFirst();
    assertThat(d.format()).isNull();
    assertThat(d.doseAmount()).isNull();
    assertThat(d.doseUnit()).isNull();
    assertThat(d.frequencyHours()).isNull();
    assertThat(d.intakeTime()).isNull();
  }
}
