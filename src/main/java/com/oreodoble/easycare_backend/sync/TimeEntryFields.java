package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.enums.TimeEntryStatus;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Validación, invariantes de transición y detección de replays para {@code time_entries}. */
final class TimeEntryFields {

  static final long OVERDUE_THRESHOLD_MS = 12L * 60 * 60 * 1000;
  static final long FUTURE_SKEW_MS = 5L * 60 * 1000;
  static final int MAX_REASON_LENGTH = 500;
  static final String REASON_ALREADY_OPEN = "ALREADY_OPEN";

  private TimeEntryFields() {}

  static TimeEntryStatus parseStatus(Object raw) {
    String value = Objects.toString(raw, "").trim().toUpperCase(Locale.ROOT);
    try {
      return TimeEntryStatus.valueOf(value);
    } catch (IllegalArgumentException ex) {
      throw badRequest("Estado de fichaje no válido.");
    }
  }

  static String normalizeReason(Object raw) {
    if (raw == null) {
      return null;
    }
    String trimmed = raw.toString().trim();
    if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
      return null;
    }
    return trimmed;
  }

  static Long epochMillis(Object raw) {
    if (raw == null) {
      return null;
    }
    if (raw instanceof Number number) {
      double d = number.doubleValue();
      if (!Double.isFinite(d)) {
        return null;
      }
      return number.longValue();
    }
    if (raw instanceof java.sql.Timestamp timestamp) {
      return SyncTimestamps.toEpochMillis(timestamp.toLocalDateTime());
    }
    if (raw instanceof LocalDateTime localDateTime) {
      return SyncTimestamps.toEpochMillis(localDateTime);
    }
    if (raw instanceof Instant instant) {
      return instant.toEpochMilli();
    }
    if (raw instanceof String string && !string.isBlank()) {
      String trimmed = string.trim();
      if ("null".equalsIgnoreCase(trimmed)) {
        return null;
      }
      try {
        return Long.parseLong(trimmed);
      } catch (NumberFormatException ignored) {
        try {
          return SyncTimestamps.toEpochMillis(LocalDateTime.parse(trimmed));
        } catch (RuntimeException ex) {
          return null;
        }
      }
    }
    return null;
  }

  static void validateRecord(
      Map<String, Object> record, Map<String, Object> existing, long dbNowMs) {
    if (record == null) {
      throw badRequest("Registro de fichaje no válido.");
    }

    String elderlyId = uuidString(record.get("elderly_id"), "elderly_id");
    String caregiverId = uuidString(record.get("caregiver_id"), "caregiver_id");
    Long clockInMs = requireEpochMillis(record.get("clock_in_at"), "clock_in_at");
    if (clockInMs > dbNowMs + FUTURE_SKEW_MS) {
      throw badRequest("La hora de entrada no puede estar en el futuro.");
    }

    TimeEntryStatus status = parseStatus(record.get("status"));
    Long clockOutMs = optionalEpochMillis(record.get("clock_out_at"), "clock_out_at");
    String reason = normalizeReason(record.get("correction_reason"));
    Long correctedAtMs = optionalEpochMillis(record.get("corrected_at"), "corrected_at");

    if (existing != null && existing.get("deleted_at") == null) {
      if (!Objects.equals(elderlyId, uuidString(existing.get("elderly_id"), "elderly_id"))
          || !Objects.equals(
              caregiverId, uuidString(existing.get("caregiver_id"), "caregiver_id"))) {
        throw badRequest("No se puede reasignar el adulto mayor o cuidador de un fichaje.");
      }
      Long existingClockInMs = epochMillis(existing.get("clock_in_at"));
      if (!Objects.equals(clockInMs, existingClockInMs)) {
        throw badRequest("No se puede modificar la hora de entrada de un fichaje.");
      }

      TimeEntryStatus existingStatus = parseStatus(existing.get("status"));
      if (existingStatus != TimeEntryStatus.OPEN) {
        if (!isIdenticalReplay(record, existing)) {
          throw badRequest("Un fichaje cerrado o corregido no se puede modificar.");
        }
        return;
      }
      if (status == TimeEntryStatus.OPEN && !isIdenticalReplay(record, existing)) {
        throw badRequest("El fichaje ya está en curso.");
      }
    }

    switch (status) {
      case OPEN -> {
        if (clockOutMs != null || reason != null || correctedAtMs != null) {
          throw badRequest("Un fichaje en curso no puede incluir salida ni corrección.");
        }
      }
      case CLOSED -> {
        if (clockOutMs == null) {
          throw badRequest("Un fichaje cerrado requiere hora de salida.");
        }
        if (clockOutMs <= clockInMs) {
          throw badRequest("La hora de salida debe ser posterior a la hora de entrada.");
        }
        if (clockOutMs > dbNowMs + FUTURE_SKEW_MS) {
          throw badRequest("La hora de salida no puede estar en el futuro.");
        }
        if (reason != null || correctedAtMs != null) {
          throw badRequest("Un fichaje cerrado normal no admite datos de corrección.");
        }
      }
      case CORRECTED -> {
        if (clockOutMs == null) {
          throw badRequest("Un fichaje corregido requiere la hora real de salida.");
        }
        if (clockOutMs <= clockInMs) {
          throw badRequest("La hora real de salida debe ser posterior a la hora de entrada.");
        }
        if (clockOutMs > dbNowMs + FUTURE_SKEW_MS) {
          throw badRequest("La hora real de salida no puede estar en el futuro.");
        }
        if (reason == null) {
          throw badRequest("El motivo de corrección es obligatorio.");
        }
        if (reason.length() > MAX_REASON_LENGTH) {
          throw badRequest(
              "El motivo de corrección no puede superar " + MAX_REASON_LENGTH + " caracteres.");
        }
        if (correctedAtMs == null) {
          throw badRequest("La fecha de corrección es obligatoria.");
        }
        if (correctedAtMs < clockOutMs) {
          throw badRequest("corrected_at no puede ser anterior a la hora de salida.");
        }
        if (correctedAtMs > dbNowMs + FUTURE_SKEW_MS) {
          throw badRequest("corrected_at no puede estar en el futuro.");
        }
        if ((correctedAtMs - clockInMs) <= OVERDUE_THRESHOLD_MS) {
          throw badRequest("Solo se corrigen fichajes que superen las 12 horas en curso.");
        }
      }
    }
  }

  static boolean isIdenticalReplay(Map<String, Object> incoming, Map<String, Object> existing) {
    if (existing == null || existing.get("deleted_at") != null) {
      return false;
    }
    if (!Objects.equals(
        safeUuidString(incoming.get("elderly_id")), safeUuidString(existing.get("elderly_id")))) {
      return false;
    }
    if (!Objects.equals(
        safeUuidString(incoming.get("caregiver_id")),
        safeUuidString(existing.get("caregiver_id")))) {
      return false;
    }
    if (!Objects.equals(
        Objects.toString(incoming.get("status"), "").trim().toUpperCase(Locale.ROOT),
        Objects.toString(existing.get("status"), "").trim().toUpperCase(Locale.ROOT))) {
      return false;
    }
    if (!Objects.equals(
        epochMillis(incoming.get("clock_in_at")), epochMillis(existing.get("clock_in_at")))) {
      return false;
    }
    if (!Objects.equals(
        epochMillis(incoming.get("clock_out_at")), epochMillis(existing.get("clock_out_at")))) {
      return false;
    }
    if (!Objects.equals(
        normalizeReason(incoming.get("correction_reason")),
        normalizeReason(existing.get("correction_reason")))) {
      return false;
    }
    return Objects.equals(
        epochMillis(incoming.get("corrected_at")), epochMillis(existing.get("corrected_at")));
  }

  static Map<String, Object> toPullRecord(Map<String, Object> row) {
    Map<String, Object> record = new LinkedHashMap<>();
    record.put("id", SyncTimestamps.uuidToString(row.get("id")));
    record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
    record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
    record.put("clock_in_at", SyncTimestamps.toEpochMillisOrNull(row.get("clock_in_at")));
    record.put("clock_out_at", SyncTimestamps.toEpochMillisOrNull(row.get("clock_out_at")));
    record.put("status", Objects.toString(row.get("status"), null));
    record.put("correction_reason", row.get("correction_reason"));
    record.put("corrected_at", SyncTimestamps.toEpochMillisOrNull(row.get("corrected_at")));
    record.put("created_at", SyncTimestamps.toEpochMillisOrNull(row.get("created_at")));
    record.put("updated_at", SyncTimestamps.toEpochMillisOrNull(row.get("updated_at")));
    return record;
  }

  static LocalDateTime toUtcLocalDateTime(Object raw) {
    Long millis = epochMillis(raw);
    if (millis == null) {
      return null;
    }
    return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneOffset.UTC);
  }

  private static Long requireEpochMillis(Object raw, String fieldName) {
    Long value = epochMillis(raw);
    if (value == null) {
      throw badRequest(fieldName + " no válido.");
    }
    return value;
  }

  private static Long optionalEpochMillis(Object raw, String fieldName) {
    if (raw == null) {
      return null;
    }
    if (raw instanceof String s && (s.isBlank() || "null".equalsIgnoreCase(s.trim()))) {
      return null;
    }
    Long value = epochMillis(raw);
    if (value == null) {
      throw badRequest(fieldName + " no válido.");
    }
    return value;
  }

  private static String uuidString(Object value, String fieldName) {
    try {
      return UUID.fromString(Objects.toString(value, "")).toString();
    } catch (IllegalArgumentException ex) {
      throw badRequest(fieldName + " no es un UUID válido.");
    }
  }

  private static String safeUuidString(Object value) {
    try {
      UUID id = SyncTimestamps.parseUuid(value);
      return id == null ? null : id.toString();
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
