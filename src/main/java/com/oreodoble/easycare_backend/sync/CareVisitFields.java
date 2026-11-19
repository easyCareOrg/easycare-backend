package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.enums.VisitCompanionType;
import com.oreodoble.easycare_backend.model.enums.VisitModality;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Strict field validation for {@code care_visits} sync payloads. */
final class CareVisitFields {

  static final String HOME_LOCATION = "Domicilio habitual";
  private static final int TITLE_MAX = 200;
  private static final int NAME_MAX = 200;
  private static final int LOCATION_MAX = 500;
  private static final int NOTES_MAX = 2000;

  private CareVisitFields() {}

  static void validate(Map<String, Object> record) {
    if (record == null) {
      throw badRequest("Registro de visita no válido.");
    }
    LocalDate visitDate = CareShiftFields.requireDate(record.get("visit_date"), "visit_date");
    LocalTime startTime = CareShiftFields.requireTime(record.get("start_time"), "start_time");
    LocalTime endTime = CareShiftFields.requireTime(record.get("end_time"), "end_time");
    if (!endTime.isAfter(startTime)) {
      throw badRequest("end_time debe ser posterior a start_time.");
    }
    String title = requireText(record.get("title"), "title", TITLE_MAX);
    optionalText(record.get("professional_name"), "professional_name", NAME_MAX);
    optionalText(record.get("specialty"), "specialty", NAME_MAX);
    VisitModality modality = parseModality(record.get("modality"));
    String location = requireText(record.get("location"), "location", LOCATION_MAX);
    parseCompanionType(record.get("companion_type"));
    optionalText(record.get("preparation_notes"), "preparation_notes", NOTES_MAX);

    if (modality == VisitModality.HOME && !HOME_LOCATION.equals(location)) {
      throw badRequest("location debe ser \"" + HOME_LOCATION + "\" para visitas HOME.");
    }
    if (modality == VisitModality.EXTERNAL && location.isBlank()) {
      throw badRequest("location es obligatorio para visitas EXTERNAL.");
    }
    Objects.requireNonNull(visitDate);
    Objects.requireNonNull(title);
  }

  static VisitModality parseModality(Object raw) {
    String value = Objects.toString(raw, "").trim().toUpperCase(Locale.ROOT);
    try {
      return VisitModality.valueOf(value);
    } catch (IllegalArgumentException ex) {
      throw badRequest("modality debe ser HOME o EXTERNAL.");
    }
  }

  static VisitCompanionType parseCompanionType(Object raw) {
    String value = Objects.toString(raw, "").trim().toUpperCase(Locale.ROOT);
    try {
      return VisitCompanionType.valueOf(value);
    } catch (IllegalArgumentException ex) {
      throw badRequest("companion_type debe ser FAMILY o ON_DUTY_CAREGIVER.");
    }
  }

  private static String requireText(Object raw, String field, int max) {
    String text = CareShiftFields.optionalString(raw);
    if (text == null || text.isBlank()) {
      throw badRequest(field + " es obligatorio.");
    }
    if (text.length() > max) {
      throw badRequest(field + " no puede superar " + max + " caracteres.");
    }
    return text.trim();
  }

  private static String optionalText(Object raw, String field, int max) {
    String text = CareShiftFields.optionalString(raw);
    if (text == null) {
      return null;
    }
    if (text.length() > max) {
      throw badRequest(field + " no puede superar " + max + " caracteres.");
    }
    return text;
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
