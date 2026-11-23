package com.oreodoble.easycare_backend.sync;

import java.time.Instant;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Shared DB wall-clock reads for sync cursors (avoids JVM/Postgres skew). */
final class SyncClocks {

  static final String DB_EPOCH_MILLIS_SQL =
      "SELECT FLOOR(EXTRACT(EPOCH FROM clock_timestamp()) * 1000)::bigint";

  private SyncClocks() {}

  static long currentEpochMillis(NamedParameterJdbcTemplate jdbc) {
    Long millis = jdbc.getJdbcTemplate().queryForObject(DB_EPOCH_MILLIS_SQL, Long.class);
    if (millis != null) {
      return millis;
    }
    return Instant.now().toEpochMilli();
  }
}
