package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.enums.VisitModality;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Strict field validation for {@code visits} sync payloads (same rules as the mobile form). */
final class VisitFields {

  /** Fixed address for HOME visits; the mobile app writes the same literal. */
  static final String HOME_LOCATION = "Domicilio habitual";

  static final int TITLE_MAX = 200;
  static final int PROFESSIONAL_MAX = 200;
  static final int LOCATION_MAX = 300;
  static final int NOTES_MAX = 2000;

  private VisitFields() {}

  static void validate(Map<String, Object> record) {
    if (record == null) {
      throw badRequest("Registro de visita no válido.");
    }
    requireText(record.get("title"), "title", TITLE_MAX);
    optionalText(record.get("professional"), "professional", PROFESSIONAL_MAX);
    VisitModality modality = parseModality(record.get("modality"));
    CareShiftFields.requireDate(record.get("visit_date"), "visit_date");
    LocalTime start = CareShiftFields.requireTime(record.get("start_time"), "start_time");
    LocalTime end = CareShiftFields.requireTime(record.get("end_time"), "end_time");
    if (!end.isAfter(start)) {
      throw badRequest("end_time debe ser posterior a start_time.");
    }
    if (modality == VisitModality.EXTERNAL) {
      requireText(record.get("location"), "location", LOCATION_MAX);
    }
    if (record.get("attendee_id") == null
        || Objects.toString(record.get("attendee_id")).isBlank()) {
      throw badRequest("attendee_id es obligatorio.");
    }
    optionalText(record.get("notes"), "notes", NOTES_MAX);
  }

  static VisitModality parseModality(Object raw) {
    String value = Objects.toString(raw, "").trim().toUpperCase(Locale.ROOT);
    try {
      return VisitModality.valueOf(value);
    } catch (IllegalArgumentException ex) {
      throw badRequest("modality debe ser HOME o EXTERNAL.");
    }
  }

  /** HOME visits always store the fixed home address, whatever the client sent. */
  static String resolveLocation(VisitModality modality, Object raw) {
    if (modality == VisitModality.HOME) {
      return HOME_LOCATION;
    }
    return Objects.toString(raw, "").trim();
  }

  /** Trimmed text, or null when blank. */
  static String optionalTrimmed(Object raw) {
    String text = CareShiftFields.optionalString(raw);
    if (text == null) {
      return null;
    }
    String trimmed = text.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private static void requireText(Object raw, String field, int max) {
    String text = optionalTrimmed(raw);
    if (text == null) {
      throw badRequest(field + " es obligatorio.");
    }
    if (text.length() > max) {
      throw badRequest(field + " no puede superar " + max + " caracteres.");
    }
  }

  private static void optionalText(Object raw, String field, int max) {
    String text = optionalTrimmed(raw);
    if (text != null && text.length() > max) {
      throw badRequest(field + " no puede superar " + max + " caracteres.");
    }
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
