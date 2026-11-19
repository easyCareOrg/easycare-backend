package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.enums.MedicationLogStatus;
import com.oreodoble.easycare_backend.service.DoseScheduleCalculator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Medication_logs sync helpers. Slot key is exactly {@code (prescription_id, scheduled_time)} where
 * {@code scheduled_time} is the UTC wall-clock LocalDateTime of the client epoch ms (Madrid
 * instant).
 */
final class MedicationLogSyncSupport {

  static final String REASON_DOSE_ALREADY_RECORDED = "DOSE_ALREADY_RECORDED";
  static final String REASON_DOSE_NO_LONGER_SCHEDULED = "DOSE_NO_LONGER_SCHEDULED";

  private MedicationLogSyncSupport() {}

  /** Exact content replay: same slot key, actor, times, status and exception reason. */
  static boolean isIdenticalReplay(Map<String, Object> incoming, Map<String, Object> existing) {
    if (existing == null || existing.get("deleted_at") != null) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("prescription_id")), uuidString(existing.get("prescription_id")))) {
      return false;
    }
    LocalDateTime incomingScheduled =
        SyncTimestamps.parseDateTimeMillis(incoming.get("scheduled_time"));
    LocalDateTime existingScheduled = toLocalDateTime(existing.get("scheduled_time"));
    if (!Objects.equals(incomingScheduled, existingScheduled)) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("caregiver_id")), uuidString(existing.get("caregiver_id")))) {
      return false;
    }
    if (!Objects.equals(
        SyncTimestamps.parseDateTimeMillis(incoming.get("administered_at")),
        toLocalDateTime(existing.get("administered_at")))) {
      return false;
    }
    if (!Objects.equals(
        Objects.toString(incoming.get("status"), ""),
        Objects.toString(existing.get("status"), ""))) {
      return false;
    }
    return Objects.equals(
        normalizeNullable(incoming.get("exception_reason")),
        normalizeNullable(existing.get("exception_reason")));
  }

  static boolean sameSlotKey(Map<String, Object> incoming, Map<String, Object> existing) {
    if (existing == null) {
      return false;
    }
    if (!Objects.equals(
        uuidString(incoming.get("prescription_id")), uuidString(existing.get("prescription_id")))) {
      return false;
    }
    return Objects.equals(
        SyncTimestamps.parseDateTimeMillis(incoming.get("scheduled_time")),
        toLocalDateTime(existing.get("scheduled_time")));
  }

  /**
   * True when {@code scheduledEpochMs} matches a DoseScheduleCalculator slot as {@code
   * slot.atZone(Europe/Madrid).toInstant().toEpochMilli()} — same client semantics. Does not accept
   * a wrong UTC wall that merely coincides with Madrid wall-clock digits.
   */
  static boolean isScheduledDose(
      LocalTime intakeTime,
      Integer frequencyHours,
      LocalDate startDate,
      LocalDate endDate,
      Long scheduledEpochMs) {
    if (scheduledEpochMs == null
        || intakeTime == null
        || frequencyHours == null
        || startDate == null) {
      return false;
    }
    LocalDate day =
        Instant.ofEpochMilli(scheduledEpochMs).atZone(DoseScheduleCalculator.ZONE).toLocalDate();
    List<LocalDateTime> slots =
        DoseScheduleCalculator.scheduledTimesOn(
            intakeTime, frequencyHours, startDate, endDate, day);
    for (LocalDateTime slot : slots) {
      long slotEpoch = slot.atZone(DoseScheduleCalculator.ZONE).toInstant().toEpochMilli();
      if (slotEpoch == scheduledEpochMs) {
        return true;
      }
    }
    return false;
  }

  static boolean confirmationDayMatchesSchedule(Long scheduledEpochMs, Long administeredEpochMs) {
    if (scheduledEpochMs == null || administeredEpochMs == null) {
      return false;
    }
    LocalDate scheduledDay =
        Instant.ofEpochMilli(scheduledEpochMs).atZone(DoseScheduleCalculator.ZONE).toLocalDate();
    LocalDate administeredDay =
        Instant.ofEpochMilli(administeredEpochMs).atZone(DoseScheduleCalculator.ZONE).toLocalDate();
    return scheduledDay.equals(administeredDay);
  }

  static Long epochMillis(Object raw) {
    if (raw == null) {
      return null;
    }
    if (raw instanceof Number number) {
      return number.longValue();
    }
    if (raw instanceof String string && !string.isBlank()) {
      try {
        return Long.parseLong(string);
      } catch (NumberFormatException ignored) {
        return SyncTimestamps.toEpochMillisOrNull(SyncTimestamps.parseDateTimeMillis(string));
      }
    }
    return SyncTimestamps.toEpochMillisOrNull(raw);
  }

  static String slotKey(UUID prescriptionId, LocalDateTime scheduledUtcWall) {
    return prescriptionId + "|" + scheduledUtcWall;
  }

  static Map<String, Object> toPullRecord(Map<String, Object> row, boolean elderlyProfile) {
    Map<String, Object> record = new HashMap<>();
    record.put("id", SyncTimestamps.uuidToString(row.get("id")));
    record.put("prescription_id", SyncTimestamps.uuidToString(row.get("prescription_id")));
    record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
    record.put("scheduled_time", SyncTimestamps.toEpochMillisOrNull(row.get("scheduled_time")));
    record.put("administered_at", SyncTimestamps.toEpochMillisOrNull(row.get("administered_at")));
    record.put("status", row.get("status"));
    if (!elderlyProfile) {
      record.put("exception_reason", row.get("exception_reason"));
    }
    record.put("created_at", SyncTimestamps.toEpochMillisOrNull(row.get("created_at")));
    record.put("updated_at", SyncTimestamps.toEpochMillisOrNull(row.get("updated_at")));
    return record;
  }

  static MedicationLogStatus parseStatus(Object raw) {
    return MedicationLogStatus.valueOf(Objects.toString(raw, "").trim().toUpperCase());
  }

  static LocalDateTime toLocalDateTime(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof LocalDateTime localDateTime) {
      return localDateTime;
    }
    if (value instanceof java.sql.Timestamp timestamp) {
      return timestamp.toLocalDateTime();
    }
    return SyncTimestamps.parseDateTimeMillis(value);
  }

  private static String uuidString(Object value) {
    UUID id = SyncTimestamps.parseUuid(value);
    return id == null ? null : id.toString();
  }

  private static String normalizeNullable(Object value) {
    if (value == null) {
      return null;
    }
    String text = value.toString();
    if (text.isBlank() || "null".equalsIgnoreCase(text)) {
      return null;
    }
    return text;
  }
}
