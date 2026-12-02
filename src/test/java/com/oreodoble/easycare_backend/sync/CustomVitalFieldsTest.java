package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class CustomVitalFieldsTest {

  @Test
  void normalizeNameStripsAccentsSubscriptsWhitespaceAndCase() {
    assertThat(CustomVitalFields.normalizeName("  Saturación   O₂ ")).isEqualTo("saturacion o2");
    assertThat(CustomVitalFields.normalizeName("Diuresis nocturna")).isEqualTo("diuresis nocturna");
    assertThat(CustomVitalFields.normalizeName("Tensión   ARTERIAL")).isEqualTo("tension arterial");
  }

  @Test
  void detectsPredefinedNamesAcrossSupportedLocales() {
    assertThat(CustomVitalFields.isPredefinedName("Tensión arterial")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Presión arterial")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Glucosa")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Pulso")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Freqüència cardíaca")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Blood pressure")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Saturación O₂")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Peso")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Pes")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Weight")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("  PESO ")).isTrue();
    assertThat(CustomVitalFields.isPredefinedName("Dolor EVA")).isFalse();
  }

  @Test
  void validateCustomVitalTypeEnforcesNameAndLengthsAndAllowsEmptyUnit() {
    Map<String, Object> validWithEmptyUnit = new HashMap<>();
    validWithEmptyUnit.put("name", "Dolor EVA");
    validWithEmptyUnit.put("unit", "");
    CustomVitalFields.validateCustomVitalType(validWithEmptyUnit);

    Map<String, Object> validNullUnit = new HashMap<>();
    validNullUnit.put("name", "Diuresis");
    validNullUnit.put("unit", null);
    CustomVitalFields.validateCustomVitalType(validNullUnit);

    Map<String, Object> blankName = new HashMap<>();
    blankName.put("name", "   ");
    blankName.put("unit", "ml");
    assertThatThrownBy(() -> CustomVitalFields.validateCustomVitalType(blankName))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> predefinedName = new HashMap<>();
    predefinedName.put("name", "  glucosa  ");
    predefinedName.put("unit", "mg/dL");
    assertThatThrownBy(() -> CustomVitalFields.validateCustomVitalType(predefinedName))
        .isInstanceOf(ResponseStatusException.class);

    for (String weightName : new String[] {"Peso", "Pes", "Weight"}) {
      Map<String, Object> weightAlias = new HashMap<>();
      weightAlias.put("name", weightName);
      weightAlias.put("unit", "kg");
      assertThatThrownBy(() -> CustomVitalFields.validateCustomVitalType(weightAlias))
          .isInstanceOf(ResponseStatusException.class);
    }

    Map<String, Object> tooLongName = new HashMap<>();
    tooLongName.put("name", "a".repeat(CustomVitalFields.NAME_MAX + 1));
    tooLongName.put("unit", "ml");
    assertThatThrownBy(() -> CustomVitalFields.validateCustomVitalType(tooLongName))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> tooLongUnit = new HashMap<>();
    tooLongUnit.put("name", "Diuresis");
    tooLongUnit.put("unit", "u".repeat(CustomVitalFields.UNIT_MAX + 1));
    assertThatThrownBy(() -> CustomVitalFields.validateCustomVitalType(tooLongUnit))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void replayHelpersCompareCanonicalContent() {
    UUID elderlyId = UUID.randomUUID();
    UUID caregiverId = UUID.randomUUID();
    UUID customTypeId = UUID.randomUUID();

    Map<String, Object> existingType =
        Map.of(
            "elderly_id", elderlyId, "caregiver_id", caregiverId, "name", "Diuresis", "unit", "ml");
    Map<String, Object> sameType =
        Map.of(
            "elderly_id",
            elderlyId.toString(),
            "caregiver_id",
            caregiverId.toString(),
            "name",
            " Diuresis ",
            "unit",
            "ml ");
    assertThat(CustomVitalFields.isIdenticalCustomVitalTypeReplay(sameType, existingType)).isTrue();

    Map<String, Object> modifiedType =
        Map.of(
            "elderly_id",
            elderlyId.toString(),
            "caregiver_id",
            caregiverId.toString(),
            "name",
            "Diuresis",
            "unit",
            "L");
    assertThat(CustomVitalFields.isIdenticalCustomVitalTypeReplay(modifiedType, existingType))
        .isFalse();

    Map<String, Object> existingVital =
        Map.of(
            "elderly_id",
            elderlyId,
            "caregiver_id",
            caregiverId,
            "type",
            "CUSTOM",
            "value_primary",
            250.0f,
            "unit",
            "ml",
            "measured_at",
            java.sql.Timestamp.valueOf(SyncTimestamps.fromEpochMillis(1700000000000L)),
            "custom_vital_type_id",
            customTypeId,
            "custom_name",
            "Diuresis");
    Map<String, Object> sameVital =
        Map.of(
            "elderly_id",
            elderlyId.toString(),
            "caregiver_id",
            caregiverId.toString(),
            "type",
            "CUSTOM",
            "value_primary",
            250.0d,
            "unit",
            "ml",
            "measured_at",
            1700000000000L,
            "custom_vital_type_id",
            customTypeId.toString(),
            "custom_name",
            "Diuresis");
    assertThat(CustomVitalFields.isIdenticalVitalSignReplay(sameVital, existingVital)).isTrue();

    Map<String, Object> modifiedVital = new HashMap<>(sameVital);
    modifiedVital.put("value_primary", 260.0d);
    assertThat(CustomVitalFields.isIdenticalVitalSignReplay(modifiedVital, existingVital))
        .isFalse();
  }
}
