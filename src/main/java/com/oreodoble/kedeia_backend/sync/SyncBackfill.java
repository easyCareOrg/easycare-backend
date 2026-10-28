package com.oreodoble.kedeia_backend.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Additive and idempotent repair for the nullable columns introduced by the mobile migrations. */
@Component
@Order(100)
@RequiredArgsConstructor
public class SyncBackfill implements ApplicationRunner {
  private final JdbcTemplate jdbc;

  @Value("${kedeia.sync.legacy-zone:UTC}")
  private String legacyZone;

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    jdbc.execute("SELECT pg_advisory_xact_lock(852)");
    jdbc.execute(
        "CREATE TABLE IF NOT EXISTS sync_data_migrations (migration_key text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP)");
    int firstRun =
        jdbc.update(
            "INSERT INTO sync_data_migrations (migration_key) VALUES ('ut852-recurrence-v1') ON CONFLICT DO NOTHING");
    if (firstRun == 0) return;
    // Repair only the rows present on first deployment. Later explicit nulls stay null.
    String localDate = "((created_at AT TIME ZONE 'UTC') AT TIME ZONE ?)::date";
    jdbc.update(
        "UPDATE routines SET start_date="
            + localDate
            + ", updated_at=CURRENT_TIMESTAMP WHERE start_date IS NULL AND recurrence <> 'CUSTOM'",
        legacyZone);
    jdbc.update(
        "UPDATE routines SET specific_dates=to_char("
            + localDate
            + ", 'YYYY-MM-DD'), updated_at=CURRENT_TIMESTAMP WHERE recurrence='CUSTOM' AND (specific_dates IS NULL OR specific_dates='')",
        legacyZone);
    jdbc.update(
        "UPDATE routines SET week_days=EXTRACT(ISODOW FROM "
            + localDate
            + ")::int::text, updated_at=CURRENT_TIMESTAMP WHERE recurrence='WEEKLY' AND (week_days IS NULL OR week_days='')",
        legacyZone);
    jdbc.update(
        "UPDATE daily_tasks t SET title=r.title, updated_at=CURRENT_TIMESTAMP FROM routines r WHERE t.routine_id=r.id AND t.title IS NULL");
  }
}
