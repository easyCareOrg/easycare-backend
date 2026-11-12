package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.config.DatabaseSeeder;
import com.oreodoble.easycare_backend.config.DatabaseSeeder.EmergencyCardSeed;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    backfillCareMemberships();
    backfillEmergencyCard();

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

  /** Patologías verosímiles para mayores que no proceden de la semilla. */
  private static final List<String> FALLBACK_PATHOLOGIES =
      List.of(
          "Hipertensión arterial, Diabetes tipo 2",
          "Hipertensión arterial, Dislipemia",
          "Artrosis de rodilla, Osteoporosis",
          "EPOC, Hipertensión arterial",
          "Hipotiroidismo",
          "Fibrilación auricular, Insuficiencia cardíaca",
          "Enfermedad de Alzheimer, Hipertensión arterial");

  private record Doctor(String name, String phone) {}

  private static final List<Doctor> FALLBACK_DOCTORS =
      List.of(
          new Doctor("Dr. Vicente Ferrer Llopis", "963 412 578"),
          new Doctor("Dra. Amparo Soler Martí", "961 275 340"),
          new Doctor("Dr. Joaquín Benlloch Pastor", "963 908 124"),
          new Doctor("Dra. Inmaculada Roig Sanchis", "962 154 687"),
          new Doctor("Dr. Salvador Climent Vidal", "965 237 801"),
          new Doctor("Dra. Rosario Peris Gil", "961 846 293"),
          new Doctor("Dra. Elena Mompó Ribera", "964 529 316"));

  /**
   * Rellena una única vez la ficha de emergencia (SIP, patologías, médico) de los mayores y el
   * teléfono de los usuarios ya existentes. Solo escribe columnas que estén a NULL y marca
   * updated_at para que el pull incremental reenvíe las filas a los móviles ya sincronizados.
   *
   * <p>Los registros de la semilla reciben exactamente los datos de {@link DatabaseSeeder} (por
   * email / nombre); el resto, datos deterministas derivados de su id/email y orden de creación. Se
   * deja al menos un mayor sin ficha para probar "No indicado": el de la semilla que no la tiene o,
   * si no existe, el último creado.
   */
  private void backfillEmergencyCard() {
    int firstRun =
        jdbc.update(
            "INSERT INTO sync_data_migrations (migration_key) VALUES ('emergency-card-v1') ON CONFLICT DO NOTHING");
    if (firstRun == 0) {
      return;
    }

    Map<String, String> seededPhones = DatabaseSeeder.seededUserPhones();
    List<Map<String, Object>> users =
        jdbc.queryForList(
            "SELECT id, email FROM users WHERE deleted_at IS NULL AND phone IS NULL ORDER BY created_at, id");
    for (Map<String, Object> user : users) {
      String email = Objects.toString(user.get("email"), user.get("id").toString());
      String phone = seededPhones.getOrDefault(email, generatedMobile(email));
      jdbc.update(
          "UPDATE users SET phone = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ? AND phone IS NULL",
          phone,
          user.get("id"));
    }

    Map<String, EmergencyCardSeed> seededCards = new HashMap<>();
    for (EmergencyCardSeed card : DatabaseSeeder.seededEmergencyCards()) {
      seededCards.put(nameKey(card.firstName(), card.lastName()), card);
    }
    List<Map<String, Object>> elderlies =
        jdbc.queryForList(
            """
            SELECT id, first_name, last_name, sip_number, pathologies, doctor_name, doctor_phone
            FROM elderlies
            WHERE deleted_at IS NULL
            ORDER BY created_at, id
            """);
    boolean seededEmptyPresent =
        elderlies.stream()
            .map(row -> seededCards.get(nameKey(row.get("first_name"), row.get("last_name"))))
            .anyMatch(
                card ->
                    card != null
                        && card.sipNumber() == null
                        && card.pathologies() == null
                        && card.doctorName() == null);
    Object keepEmptyId =
        !seededEmptyPresent && elderlies.size() > 1 ? elderlies.getLast().get("id") : null;

    int fallbackIndex = 0;
    for (Map<String, Object> row : elderlies) {
      Object id = row.get("id");
      if (id.equals(keepEmptyId)) {
        continue;
      }
      EmergencyCardSeed card =
          seededCards.get(nameKey(row.get("first_name"), row.get("last_name")));
      if (card == null) {
        Doctor doctor = FALLBACK_DOCTORS.get(fallbackIndex % FALLBACK_DOCTORS.size());
        card =
            new EmergencyCardSeed(
                null,
                null,
                String.valueOf(10_000_000 + Math.floorMod(id.toString().hashCode(), 90_000_000)),
                FALLBACK_PATHOLOGIES.get(fallbackIndex % FALLBACK_PATHOLOGIES.size()),
                doctor.name(),
                doctor.phone());
        fallbackIndex++;
      }

      String sip = row.get("sip_number") != null ? null : card.sipNumber();
      String pathologies = row.get("pathologies") != null ? null : card.pathologies();
      // Médico y su teléfono van en pareja: solo se rellenan si ambos están vacíos.
      boolean fillDoctor = row.get("doctor_name") == null && row.get("doctor_phone") == null;
      String doctorName = fillDoctor ? card.doctorName() : null;
      String doctorPhone = fillDoctor ? card.doctorPhone() : null;
      if (sip == null && pathologies == null && doctorName == null && doctorPhone == null) {
        continue;
      }
      jdbc.update(
          """
          UPDATE elderlies
          SET sip_number = COALESCE(sip_number, ?),
              pathologies = COALESCE(pathologies, ?),
              doctor_name = COALESCE(doctor_name, ?),
              doctor_phone = COALESCE(doctor_phone, ?),
              updated_at = CURRENT_TIMESTAMP
          WHERE id = ?
          """,
          sip,
          pathologies,
          doctorName,
          doctorPhone,
          id);
    }
  }

  private static String nameKey(Object firstName, Object lastName) {
    return Objects.toString(firstName, "").trim() + "|" + Objects.toString(lastName, "").trim();
  }

  /** Móvil español determinista (6xx xxx xxx) derivado de la semilla dada. */
  private static String generatedMobile(String seed) {
    String digits = String.format("%08d", Math.floorMod(seed.hashCode(), 100_000_000));
    return "6" + digits.substring(0, 2) + " " + digits.substring(2, 5) + " " + digits.substring(5);
  }
}
