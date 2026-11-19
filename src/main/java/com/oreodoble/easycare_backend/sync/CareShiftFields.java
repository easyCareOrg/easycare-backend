package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.enums.CareShiftAssignmentType;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Strict, deterministic field validation for {@code care_shifts} sync payloads. */
final class CareShiftFields {

  private static final Pattern HH_MM = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
  private static final int NOTES_MAX = 2000;

  private CareShiftFields() {}

  static void validate(Map<String, Object> record) {
    if (record == null) {
      throw badRequest("Registro de turno no válido.");
    }
    CareShiftAssignmentType type = parseType(record.get("assignment_type"));
    LocalDate startDate = requireDate(record.get("start_date"), "start_date");
    LocalDate endDate = optionalDate(record.get("end_date"), "end_date");
    String weekDays = optionalString(record.get("week_days"));
    LocalTime startTime = requireTime(record.get("start_time"), "start_time");
    LocalTime endTime = requireTime(record.get("end_time"), "end_time");
    String notes = optionalString(record.get("notes"));

    if (startTime.equals(endTime)) {
      throw badRequest("start_time y end_time no pueden ser iguales.");
    }

    if (notes != null && notes.length() > NOTES_MAX) {
      throw badRequest("notes no puede superar " + NOTES_MAX + " caracteres.");
    }

    switch (type) {
      case ONCE -> {
        if (endDate != null) {
          throw badRequest("end_date debe ser null para turnos ONCE.");
        }
        if (weekDays != null) {
          throw badRequest("week_days debe ser null para turnos ONCE.");
        }
      }
      case WEEKLY -> {
        if (weekDays == null) {
          throw badRequest("week_days es obligatorio para turnos WEEKLY.");
        }
        validateWeekDays(weekDays);
        if (endDate != null && endDate.isBefore(startDate)) {
          throw badRequest("end_date no puede ser anterior a start_date.");
        }
      }
    }
  }

  static CareShiftAssignmentType parseType(Object raw) {
    String value = Objects.toString(raw, "").trim().toUpperCase(Locale.ROOT);
    try {
      return CareShiftAssignmentType.valueOf(value);
    } catch (IllegalArgumentException ex) {
      throw badRequest("assignment_type debe ser ONCE o WEEKLY.");
    }
  }

  static LocalDate requireDate(Object raw, String field) {
    LocalDate date = optionalDate(raw, field);
    if (date == null) {
      throw badRequest(field + " es obligatorio (yyyy-MM-dd).");
    }
    return date;
  }

  static LocalDate optionalDate(Object raw, String field) {
    if (raw == null) {
      return null;
    }
    String text = raw.toString().trim();
    if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
      return null;
    }
    try {
      return LocalDate.parse(text);
    } catch (DateTimeParseException ex) {
      throw badRequest(field + " debe ser una fecha ISO yyyy-MM-dd.");
    }
  }

  static LocalTime requireTime(Object raw, String field) {
    if (raw == null) {
      throw badRequest(field + " es obligatorio (HH:mm).");
    }
    String text = raw.toString().trim();
    if (!HH_MM.matcher(text).matches()) {
      throw badRequest(field + " debe tener formato HH:mm.");
    }
    try {
      return LocalTime.parse(text);
    } catch (DateTimeParseException ex) {
      throw badRequest(field + " debe tener formato HH:mm.");
    }
  }

  static String optionalString(Object raw) {
    if (raw == null) {
      return null;
    }
    String text = raw.toString();
    if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
      return null;
    }
    return text;
  }

  static String formatHhMm(LocalTime time) {
    if (time == null) {
      return null;
    }
    return String.format("%02d:%02d", time.getHour(), time.getMinute());
  }

  static String normalizeWeekDays(String weekDays) {
    validateWeekDays(weekDays);
    return weekDays;
  }

  private static void validateWeekDays(String weekDays) {
    String[] parts = weekDays.split(",", -1);
    if (parts.length == 0) {
      throw badRequest("week_days CSV no válido.");
    }
    Set<Integer> seen = new LinkedHashSet<>();
    for (String part : parts) {
      if (part == null || part.isBlank()) {
        throw badRequest("week_days CSV no válido.");
      }
      String token = part.trim();
      if (!token.chars().allMatch(Character::isDigit)) {
        throw badRequest("week_days solo admite días ISO 1..7.");
      }
      int day;
      try {
        day = Integer.parseInt(token);
      } catch (NumberFormatException ex) {
        throw badRequest("week_days solo admite días ISO 1..7.");
      }
      if (day < 1 || day > 7) {
        throw badRequest("week_days solo admite días ISO 1..7.");
      }
      if (!seen.add(day)) {
        throw badRequest("week_days no admite días duplicados.");
      }
    }
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
