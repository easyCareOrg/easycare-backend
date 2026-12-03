package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class TimeEntryFieldsTest {

  private static final UUID ELDERLY_ID = UUID.randomUUID();
  private static final UUID CAREGIVER_ID = UUID.randomUUID();

  @Test
  void acceptsValidOpenClosedAndCorrectedEntries() {
    long now = 1_760_000_000_000L;
    long clockIn = now - 3_600_000L;
    long clockOut = now - 60_000L;

    assertThatCode(
            () ->
                TimeEntryFields.validateRecord(entry("OPEN", clockIn, null, null, null), null, now))
        .doesNotThrowAnyException();

    assertThatCode(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CLOSED", clockIn, clockOut, null, null), null, now))
        .doesNotThrowAnyException();

    long overdueIn = now - (13L * 3_600_000L);
    long overdueOut = now - (5L * 3_600_000L);
    assertThatCode(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CORRECTED", overdueIn, overdueOut, "Olvidé fichar la salida", now),
                    null,
                    now))
        .doesNotThrowAnyException();
  }

  @Test
  void preservesRealElapsedMillisAcrossMidnightAndDstTransitions() {
    ZoneId madrid = ZoneId.of("Europe/Madrid");
    // Spring forward 2026-03-29: 01:30 CET -> 03:30 CEST = 1 real hour elapsed.
    long springIn = ZonedDateTime.of(2026, 3, 29, 1, 30, 0, 0, madrid).toInstant().toEpochMilli();
    long springOut = ZonedDateTime.of(2026, 3, 29, 3, 30, 0, 0, madrid).toInstant().toEpochMilli();
    assertThat(springOut - springIn).isEqualTo(3_600_000L);

    // Autumn fallback 2026-10-25: 01:30 CEST -> 03:30 CET = 3 real hours elapsed.
    long autumnIn = ZonedDateTime.of(2026, 10, 25, 1, 30, 0, 0, madrid).toInstant().toEpochMilli();
    long autumnOut = ZonedDateTime.of(2026, 10, 25, 3, 30, 0, 0, madrid).toInstant().toEpochMilli();
    assertThat(autumnOut - autumnIn).isEqualTo(3L * 3_600_000L);

    assertThatCode(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CLOSED", springIn, springOut, null, null), null, springOut))
        .doesNotThrowAnyException();
    assertThatCode(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CLOSED", autumnIn, autumnOut, null, null), null, autumnOut))
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsInvalidTimesReasonsAndClosedMutations() {
    long now = 1_760_000_000_000L;
    long clockIn = now - 3_600_000L;

    assertThatThrownBy(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CLOSED", clockIn, clockIn, null, null), null, now))
        .isInstanceOf(ResponseStatusException.class);

    assertThatThrownBy(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CLOSED", clockIn, now + 600_000L, null, null), null, now))
        .isInstanceOf(ResponseStatusException.class);

    long overdueIn = now - (13L * 3_600_000L);
    assertThatThrownBy(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CORRECTED", overdueIn, overdueIn + 3_600_000L, "   ", now), null, now))
        .isInstanceOf(ResponseStatusException.class);

    assertThatThrownBy(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CORRECTED", clockIn, clockIn + 1_800_000L, "Motivo", now), null, now))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> existingClosed = dbRow("CLOSED", clockIn, clockIn + 1_800_000L, null, null);
    assertThat(
            TimeEntryFields.isIdenticalReplay(
                entry("CLOSED", clockIn, clockIn + 1_800_000L, null, null), existingClosed))
        .isTrue();

    assertThatThrownBy(
            () ->
                TimeEntryFields.validateRecord(
                    entry("CLOSED", clockIn, clockIn + 2_400_000L, null, null),
                    existingClosed,
                    now))
        .isInstanceOf(ResponseStatusException.class);
  }

  private Map<String, Object> entry(
      String status, long clockIn, Long clockOut, String reason, Long correctedAt) {
    Map<String, Object> map = new HashMap<>();
    map.put("elderly_id", ELDERLY_ID.toString());
    map.put("caregiver_id", CAREGIVER_ID.toString());
    map.put("clock_in_at", clockIn);
    map.put("clock_out_at", clockOut);
    map.put("status", status);
    map.put("correction_reason", reason);
    map.put("corrected_at", correctedAt);
    return map;
  }

  private Map<String, Object> dbRow(
      String status, long clockIn, Long clockOut, String reason, Long correctedAt) {
    Map<String, Object> map = new HashMap<>();
    map.put("elderly_id", ELDERLY_ID);
    map.put("caregiver_id", CAREGIVER_ID);
    map.put("clock_in_at", ts(clockIn));
    map.put("clock_out_at", clockOut == null ? null : ts(clockOut));
    map.put("status", status);
    map.put("correction_reason", reason);
    map.put("corrected_at", correctedAt == null ? null : ts(correctedAt));
    map.put("deleted_at", null);
    return map;
  }

  private Timestamp ts(long millis) {
    return Timestamp.valueOf(LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneOffset.UTC));
  }
}
