package com.oreodoble.easycare_backend.sync;

import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;

final class SyncTimestamps {

  private SyncTimestamps() {}

  static LocalDateTime fromEpochMillis(Long millis) {
    if (millis == null) {
      return null;
    }
    return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneOffset.UTC);
  }

  static long toEpochMillis(LocalDateTime value) {
    if (value == null) {
      return 0L;
    }
    return value.toInstant(ZoneOffset.UTC).toEpochMilli();
  }

  static Long toEpochMillisOrNull(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof Timestamp timestamp) {
      // PostgreSQL columns are timestamp WITHOUT time zone, storing UTC wall-clock values.
      // toInstant() would interpret them in the JVM's default zone and shift sync cursors.
      return toEpochMillis(timestamp.toLocalDateTime());
    }
    if (value instanceof LocalDateTime localDateTime) {
      return toEpochMillis(localDateTime);
    }
    if (value instanceof Instant instant) {
      return instant.toEpochMilli();
    }
    return null;
  }

  static String toIsoDate(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof Date date) {
      return date.toLocalDate().toString();
    }
    if (value instanceof LocalDate localDate) {
      return localDate.toString();
    }
    return value.toString();
  }

  static String toIsoTime(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof Time time) {
      return time.toLocalTime().toString();
    }
    if (value instanceof LocalTime localTime) {
      return localTime.toString();
    }
    return value.toString();
  }

  static LocalDate parseDate(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof String string && !string.isBlank()) {
      return LocalDate.parse(string);
    }
    return null;
  }

  static LocalTime parseTime(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof String string && !string.isBlank()) {
      return LocalTime.parse(string);
    }
    return null;
  }

  static LocalDateTime parseDateTimeMillis(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof Number number) {
      return fromEpochMillis(number.longValue());
    }
    if (value instanceof String string && !string.isBlank()) {
      try {
        return fromEpochMillis(Long.parseLong(string));
      } catch (NumberFormatException ignored) {
        return LocalDateTime.parse(string);
      }
    }
    return null;
  }

  static UUID parseUuid(Object value) {
    if (value == null) {
      return null;
    }
    return UUID.fromString(value.toString());
  }

  static String uuidToString(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof UUID uuid) {
      return uuid.toString();
    }
    return value.toString();
  }
}
