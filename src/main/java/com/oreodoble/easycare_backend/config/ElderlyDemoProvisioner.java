package com.oreodoble.easycare_backend.config;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.Routine;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.Visit;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.model.enums.RoutineRecurrence;
import com.oreodoble.easycare_backend.model.enums.VisitModality;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Local-only fixture for the Adulto mayor demo login. Enabled solely via {@code
 * easycare.development.elderly-demo=true} (Maven {@code spring-boot:run} default-cli) and only when
 * the datasource URL targets PostgreSQL on loopback. Idempotent: if either reserved email already
 * exists (including soft-deleted rows), leaves the database untouched.
 */
@Component
@Order(110)
@ConditionalOnProperty(
    name = "easycare.development.elderly-demo",
    havingValue = "true",
    matchIfMissing = false)
@RequiredArgsConstructor
@Slf4j
public class ElderlyDemoProvisioner implements ApplicationRunner {

  public static final String ELDERLY_EMAIL = "adulto.mayor.demo@easycare.test";
  public static final String COORDINATOR_EMAIL = "coordinacion.adulto.mayor.demo@easycare.test";

  /** Public local demo password (contract with mobile). Never log this value. */
  public static final String ELDERLY_DEMO_PASSWORD = "EasyCareLocalDemo-AdultoMayor";

  private static final ZoneId DEMO_ZONE = ZoneId.of("Europe/Madrid");

  /** Distinct from SyncBackfill (852); released automatically at transaction end. */
  private static final long ADVISORY_LOCK_KEY = 2_026_112_1L;

  private final EntityManager entityManager;
  private final PasswordEncoder passwordEncoder;
  private final JdbcTemplate jdbc;
  private final Environment environment;

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    String datasourceUrl = environment.getProperty("spring.datasource.url", "");
    if (!LocalPostgresDatasource.isLoopbackUrl(datasourceUrl)) {
      log.info(
          "Elderly demo provisioner skipped: spring.datasource.url is not a PostgreSQL loopback"
              + " URL");
      return;
    }
    provisionIfAbsent();
  }

  /**
   * Inserts the fictional circle when neither reserved email exists. Invoked only from {@link #run}
   * so the advisory xact lock and all inserts share that transaction.
   */
  private void provisionIfAbsent() {
    jdbc.execute("SELECT pg_advisory_xact_lock(" + ADVISORY_LOCK_KEY + ")");

    // Include soft-deleted rows: unique email still blocks insert.
    Long reservedCount =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM users WHERE email IN (?, ?)",
            Long.class,
            ELDERLY_EMAIL,
            COORDINATOR_EMAIL);
    if (reservedCount != null && reservedCount > 0) {
      log.info("Elderly demo accounts already present; skipping provision");
      return;
    }

    String elderlyPasswordHash = passwordEncoder.encode(ELDERLY_DEMO_PASSWORD);
    String coordinatorPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());

    User coordinator =
        User.builder()
            .firstName("Coord")
            .lastName("Demo")
            .email(COORDINATOR_EMAIL)
            .passwordHash(coordinatorPasswordHash)
            .role(Role.FAMILY_COORDINATOR)
            .onboardingComplete(true)
            .build();
    entityManager.persist(coordinator);

    User elderlyUser =
        User.builder()
            .firstName("Adulto")
            .lastName("Mayor Demo")
            .email(ELDERLY_EMAIL)
            .passwordHash(elderlyPasswordHash)
            .role(Role.ELDERLY)
            .onboardingComplete(true)
            .build();
    entityManager.persist(elderlyUser);

    LocalDate today = LocalDate.now(DEMO_ZONE);

    Elderly elderly =
        Elderly.builder()
            .familyCoordinator(coordinator)
            .firstName("Adulto")
            .lastName("Mayor Demo")
            .build();
    entityManager.persist(elderly);
    entityManager.flush();

    entityManager.persist(
        CareMembership.builder()
            .elderly(elderly)
            .user(coordinator)
            .roles(CareMembership.serializeRoles(Role.FAMILY_COORDINATOR))
            .status(MembershipStatus.ACTIVE)
            .build());

    entityManager.persist(
        CareMembership.builder()
            .elderly(elderly)
            .user(elderlyUser)
            .roles(CareMembership.serializeRoles(Role.ELDERLY))
            .status(MembershipStatus.ACTIVE)
            .build());

    Medication medication =
        Medication.builder()
            .elderly(elderly)
            .name("Medicamento demo")
            .activeIngredient("Principio activo demo")
            .format(MedicationFormat.PILL)
            .build();
    entityManager.persist(medication);

    entityManager.persist(
        Prescription.builder()
            .elderly(elderly)
            .medication(medication)
            .doseAmount(new BigDecimal("1"))
            .doseUnit("unidad")
            .frequencyHours(24)
            .intakeTime(LocalTime.of(9, 0))
            .startDate(today.minusDays(1))
            .endDate(null)
            .instructions("Pauta demo local")
            .build());

    entityManager.persist(
        Routine.builder()
            .elderly(elderly)
            .title("Rutina diaria demo")
            .description("Rutina ficticia de desarrollo")
            .recurrence(RoutineRecurrence.DAILY)
            .scheduledTime(LocalTime.of(10, 30))
            .startDate(today.minusDays(1))
            .isCritical(false)
            .build());

    entityManager.persist(
        Visit.builder()
            .elderly(elderly)
            .title("Visita demo")
            .professional("Profesional demo")
            .modality(VisitModality.HOME)
            .visitDate(today)
            .startTime(LocalTime.of(11, 0))
            .endTime(LocalTime.of(11, 30))
            .location("Domicilio habitual")
            .attendee(coordinator)
            .notes("Visita ficticia del día (Europe/Madrid)")
            .build());

    log.info("Provisioned local elderly demo account ({})", ELDERLY_EMAIL);
  }
}
