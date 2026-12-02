package com.oreodoble.easycare_backend.sync;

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

  @Value("${easycare.sync.legacy-zone:UTC}")
  private String legacyZone;

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    jdbc.execute("SELECT pg_advisory_xact_lock(852)");
    jdbc.execute(
        "CREATE TABLE IF NOT EXISTS sync_data_migrations (migration_key text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP)");
    jdbc.execute("ALTER TABLE routines DROP CONSTRAINT IF EXISTS routines_recurrence_check");
    jdbc.execute(
        "ALTER TABLE routines ADD CONSTRAINT routines_recurrence_check CHECK (recurrence IN ('DAILY', 'WEEKLY', 'CUSTOM', 'MONTHLY'))");

    // Hibernate EnumType.STRING on users.role creates a varchar CHECK; widen it for ELDERLY
    // (same DROP/ADD pattern as routines_recurrence_check). Migration key records the upgrade.
    jdbc.execute("ALTER TABLE users DROP CONSTRAINT IF EXISTS users_role_check");
    jdbc.execute(
        "ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IS NULL OR role IN ('FAMILY_COORDINATOR','CAREGIVER','ELDERLY'))");
    jdbc.update(
        "INSERT INTO sync_data_migrations (migration_key) VALUES ('role-elderly-v1') ON CONFLICT DO NOTHING");

    jdbc.execute("ALTER TABLE vital_signs DROP CONSTRAINT IF EXISTS vital_signs_type_check");
    jdbc.execute(
        "ALTER TABLE vital_signs ADD CONSTRAINT vital_signs_type_check CHECK (type IN ('BLOOD_PRESSURE','HEART_RATE','TEMPERATURE','GLUCOSE','OXYGEN_SATURATION','WEIGHT','CUSTOM'))");
    jdbc.execute(
        "CREATE UNIQUE INDEX IF NOT EXISTS ux_custom_vital_types_elderly_normalized_name ON custom_vital_types (elderly_id, normalized_name) WHERE deleted_at IS NULL");
    jdbc.update(
        "INSERT INTO sync_data_migrations (migration_key) VALUES ('custom-vitals-v1') ON CONFLICT DO NOTHING");

    backfillCareMemberships();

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

  private void backfillCareMemberships() {
    int firstMembershipRun =
        jdbc.update(
            "INSERT INTO sync_data_migrations (migration_key) VALUES ('care-memberships-backfill-v1') ON CONFLICT DO NOTHING");
    if (firstMembershipRun == 0) {
      return;
    }

    // 1. Migrar coordinadores familiares desde elderlies.family_coordinator_id
    jdbc.update(
        """
        INSERT INTO care_memberships (id, elderly_id, user_id, roles, status, created_at, updated_at, deleted_at)
        SELECT gen_random_uuid(), e.id, e.family_coordinator_id, '["FAMILY_COORDINATOR"]', 'ACTIVE',
               COALESCE(e.created_at, CURRENT_TIMESTAMP), COALESCE(e.updated_at, CURRENT_TIMESTAMP), e.deleted_at
        FROM elderlies e
        WHERE e.family_coordinator_id IS NOT NULL
        ON CONFLICT (elderly_id, user_id) DO UPDATE
          SET roles = CASE
            WHEN care_memberships.roles NOT LIKE '%FAMILY_COORDINATOR%'
            THEN '["CAREGIVER","FAMILY_COORDINATOR"]'
            ELSE care_memberships.roles
          END,
          updated_at = CURRENT_TIMESTAMP
        """);

    // 2. Migrar cuidadores desde caregiver_assignments (fusionando roles si el usuario ya era
    // coordinador)
    jdbc.update(
        """
        INSERT INTO care_memberships (id, elderly_id, user_id, roles, status, created_at, updated_at, deleted_at)
        SELECT ca.id, ca.elderly_id, ca.caregiver_id, '["CAREGIVER"]', ca.status,
               COALESCE(ca.created_at, CURRENT_TIMESTAMP), COALESCE(ca.updated_at, CURRENT_TIMESTAMP), ca.deleted_at
        FROM caregiver_assignments ca
        ON CONFLICT (elderly_id, user_id) DO UPDATE
          SET roles = CASE
            WHEN care_memberships.roles NOT LIKE '%CAREGIVER%'
            THEN '["CAREGIVER","FAMILY_COORDINATOR"]'
            ELSE care_memberships.roles
          END,
          status = CASE
            WHEN care_memberships.status = 'ACTIVE' OR EXCLUDED.status = 'ACTIVE' THEN 'ACTIVE'
            ELSE EXCLUDED.status
          END,
          updated_at = CURRENT_TIMESTAMP
        """);
  }
}
