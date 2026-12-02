package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.enums.VitalSignType;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Normalization, validation, and replay helpers for {@code custom_vital_types} and {@code
 * vital_signs}.
 */
final class CustomVitalFields {

  static final int NAME_MAX = 60;
  static final int UNIT_MAX = 30;
  static final String REASON_ALREADY_EXISTS = "CUSTOM_VITAL_ALREADY_EXISTS";

  private static final Pattern MULTI_WHITESPACE = Pattern.compile("\\s+");
  private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

  private static final Set<String> PREDEFINED_NORMALIZED_NAMES =
      Set.of(
          "tension arterial",
          "presion arterial",
          "tensio arterial",
          "pressio arterial",
          "blood pressure",
          "blood_pressure",
          "saturacion o2",
          "saturacion de oxigeno",
          "saturacio o2",
          "saturacio d'oxigen",
          "o2 saturation",
          "oxygen saturation",
          "oxygen_saturation",
          "pulso",
          "frecuencia cardiaca",
          "pols",
          "frequencia cardiaca",
          "pulse",
          "heart rate",
          "heart_rate",
          "glucosa",
          "glucose",
          "temperatura",
          "temperature",
          "peso",
          "pes",
          "weight");

  private CustomVitalFields() {}

  static String cleanText(Object raw) {
    if (raw == null) {
      return "";
    }
    String text = raw.toString().trim();
    if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
      return "";
    }
    return MULTI_WHITESPACE.matcher(text).replaceAll(" ");
  }

  static String cleanNullableText(Object raw) {
    String cleaned = cleanText(raw);
    return cleaned.isEmpty() ? null : cleaned;
  }

  static String normalizeName(Object raw) {
    String cleaned = cleanText(raw);
    if (cleaned.isEmpty()) {
      return "";
    }
    String decomposed = Normalizer.normalize(cleaned, Normalizer.Form.NFKD);
    return COMBINING_MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
  }

  static boolean isPredefinedName(Object raw) {
    String normalized = normalizeName(raw);
    return !normalized.isEmpty() && PREDEFINED_NORMALIZED_NAMES.contains(normalized);
  }

  static void validateCustomVitalType(Map<String, Object> record) {
    if (record == null) {
      throw badRequest("Registro de constante personalizada no válido.");
    }
    String name = cleanText(record.get("name"));
    if (name.isEmpty()) {
      throw badRequest("El nombre de la constante personalizada es obligatorio.");
    }
    if (name.length() > NAME_MAX) {
      throw badRequest("El nombre no puede superar " + NAME_MAX + " caracteres.");
    }
    if (isPredefinedName(name)) {
      throw badRequest("Ya existe una constante predefinida con ese nombre.");
    }
    String unit = cleanText(record.get("unit"));
    if (unit.length() > UNIT_MAX) {
      throw badRequest("La unidad de medida no puede superar " + UNIT_MAX + " caracteres.");
    }
  }

  static VitalSignType parseVitalSignType(Object raw) {
    String value = Objects.toString(raw, "").trim().toUpperCase(Locale.ROOT);
    try {
      return VitalSignType.valueOf(value);
    } catch (IllegalArgumentException ex) {
      throw badRequest("Tipo de constante vital no válido.");
    }
  }

  static boolean isIdenticalCustomVitalTypeReplay(
      Map<String, Object> incoming, Map<String, Object> existing) {
    if (existing == null || existing.get("deleted_at") != null) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("elderly_id")), uuidString(existing.get("elderly_id")))) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("caregiver_id")), uuidString(existing.get("caregiver_id")))) {
      return false;
    }
    if (!Objects.equals(cleanText(incoming.get("name")), cleanText(existing.get("name")))) {
      return false;
    }
    return Objects.equals(cleanText(incoming.get("unit")), cleanText(existing.get("unit")));
  }

  static boolean isIdenticalVitalSignReplay(
      Map<String, Object> incoming, Map<String, Object> existing) {
    if (existing == null || existing.get("deleted_at") != null) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("elderly_id")), uuidString(existing.get("elderly_id")))) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("caregiver_id")), uuidString(existing.get("caregiver_id")))) {
      return false;
    }
    if (!Objects.equals(
        Objects.toString(incoming.get("type"), "").trim().toUpperCase(Locale.ROOT),
        Objects.toString(existing.get("type"), "").trim().toUpperCase(Locale.ROOT))) {
      return false;
    }
    if (!sameFloat(incoming.get("value_primary"), existing.get("value_primary"))) {
      return false;
    }
    if (!sameFloat(incoming.get("value_secondary"), existing.get("value_secondary"))) {
      return false;
    }
    if (!Objects.equals(cleanText(incoming.get("unit")), cleanText(existing.get("unit")))) {
      return false;
    }
    LocalDateTime incomingMeasured =
        SyncTimestamps.parseDateTimeMillis(incoming.get("measured_at"));
    LocalDateTime existingMeasured = toLocalDateTime(existing.get("measured_at"));
    if (!Objects.equals(incomingMeasured, existingMeasured)) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("custom_vital_type_id")),
        uuidString(existing.get("custom_vital_type_id")))) {
      return false;
    }
    return Objects.equals(
        cleanNullableText(incoming.get("custom_name")),
        cleanNullableText(existing.get("custom_name")));
  }

  static Map<String, Object> toPullRecord(Map<String, Object> row) {
    Map<String, Object> record = new LinkedHashMap<>();
    record.put("id", SyncTimestamps.uuidToString(row.get("id")));
    record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
    record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
    record.put("name", row.get("name"));
    record.put("unit", row.get("unit") != null ? row.get("unit") : "");
    record.put("created_at", SyncTimestamps.toEpochMillisOrNull(row.get("created_at")));
    record.put("updated_at", SyncTimestamps.toEpochMillisOrNull(row.get("updated_at")));
    return record;
  }

  private static boolean sameFloat(Object a, Object b) {
    if (a == null && b == null) {
      return true;
    }
    if (!(a instanceof Number left) || !(b instanceof Number right)) {
      return false;
    }
    return Float.compare(left.floatValue(), right.floatValue()) == 0;
  }

  private static String uuidString(Object value) {
    UUID id = SyncTimestamps.parseUuid(value);
    return id == null ? null : id.toString();
  }

  private static LocalDateTime toLocalDateTime(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof LocalDateTime localDateTime) {
      return localDateTime;
    }
    if (value instanceof Timestamp timestamp) {
      return timestamp.toLocalDateTime();
    }
    return SyncTimestamps.parseDateTimeMillis(value);
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
