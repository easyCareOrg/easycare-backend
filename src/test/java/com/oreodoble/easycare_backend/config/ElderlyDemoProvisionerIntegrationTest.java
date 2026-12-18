package com.oreodoble.easycare_backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.Role;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Uses the Spring-configured test datasource (CI/QA isolated Postgres). Does not enable the demo
 * runner bean; invokes {@link ElderlyDemoProvisioner#run} explicitly inside a rollback transaction.
 */
@SpringBootTest
class ElderlyDemoProvisionerIntegrationTest {

  @Autowired private EntityManager entityManager;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private Environment environment;

  @Test
  @Transactional
  void provisionsExclusiveElderlyDemoEvenWhenUsersAlreadyExistAndIsIdempotent() {
    Long preexistingUsers =
        jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL", Long.class);
    if (preexistingUsers == null || preexistingUsers == 0) {
      entityManager.persist(
          User.builder()
              .firstName("Preexisting")
              .lastName("User")
              .email("preexisting-" + UUID.randomUUID() + "@example.com")
              .passwordHash(passwordEncoder.encode("test-password"))
              .role(Role.FAMILY_COORDINATOR)
              .onboardingComplete(true)
              .build());
      entityManager.flush();
      preexistingUsers =
          jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL", Long.class);
    }
    assertThat(preexistingUsers).isNotNull().isGreaterThan(0);
    assertThat(countReservedUsersIncludingDeleted()).isZero();

    ElderlyDemoProvisioner provisioner =
        new ElderlyDemoProvisioner(entityManager, passwordEncoder, jdbc, environment);

    provisioner.run(new DefaultApplicationArguments());
    entityManager.flush();
    assertDemoCircle();

    long reservedAfterFirst = countReservedUsersIncludingDeleted();
    long elderlyMembershipsAfterFirst = countActiveElderlyMemberships();

    // Collision skip: reserved emails now exist from this test's own first provision.
    provisioner.run(new DefaultApplicationArguments());
    entityManager.flush();

    assertThat(countReservedUsersIncludingDeleted()).isEqualTo(reservedAfterFirst);
    assertThat(countActiveElderlyMemberships()).isEqualTo(elderlyMembershipsAfterFirst);
    assertDemoCircle();
  }

  private void assertDemoCircle() {
    UUID elderlyUserId =
        jdbc.queryForObject(
            "SELECT id FROM users WHERE email = ? AND deleted_at IS NULL",
            UUID.class,
            ElderlyDemoProvisioner.ELDERLY_EMAIL);
    UUID coordinatorId =
        jdbc.queryForObject(
            "SELECT id FROM users WHERE email = ? AND deleted_at IS NULL",
            UUID.class,
            ElderlyDemoProvisioner.COORDINATOR_EMAIL);
    assertThat(elderlyUserId).isNotNull();
    assertThat(coordinatorId).isNotNull();

    String role =
        jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, elderlyUserId);
    Boolean onboarding =
        jdbc.queryForObject(
            "SELECT onboarding_complete FROM users WHERE id = ?", Boolean.class, elderlyUserId);
    assertThat(role).isEqualTo(Role.ELDERLY.name());
    assertThat(onboarding).isTrue();

    List<String> elderlyRoles =
        jdbc.query(
            """
            SELECT roles FROM care_memberships
            WHERE user_id = ? AND status = 'ACTIVE' AND deleted_at IS NULL
            """,
            (rs, rowNum) -> rs.getString("roles"),
            elderlyUserId);
    assertThat(elderlyRoles).hasSize(1);
    assertThat(CareMembership.parseRoles(elderlyRoles.getFirst())).isEqualTo(Set.of(Role.ELDERLY));

    UUID demoElderlyId =
        jdbc.queryForObject(
            """
            SELECT elderly_id FROM care_memberships
            WHERE user_id = ? AND status = 'ACTIVE' AND deleted_at IS NULL
            """,
            UUID.class,
            elderlyUserId);
    assertThat(demoElderlyId).isNotNull();

    List<UUID> circleUserIds =
        jdbc.query(
            """
            SELECT user_id FROM care_memberships
            WHERE elderly_id = ? AND status = 'ACTIVE' AND deleted_at IS NULL
            """,
            (rs, rowNum) -> rs.getObject("user_id", UUID.class),
            demoElderlyId);
    assertThat(circleUserIds).containsExactlyInAnyOrder(elderlyUserId, coordinatorId);

    Long otherLinks =
        jdbc.queryForObject(
            """
            SELECT COUNT(*) FROM care_memberships
            WHERE user_id = ? AND elderly_id <> ? AND deleted_at IS NULL
            """,
            Long.class,
            elderlyUserId,
            demoElderlyId);
    assertThat(otherLinks).isZero();
  }

  private long countReservedUsersIncludingDeleted() {
    Long count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM users WHERE email IN (?, ?)",
            Long.class,
            ElderlyDemoProvisioner.ELDERLY_EMAIL,
            ElderlyDemoProvisioner.COORDINATOR_EMAIL);
    return count == null ? 0 : count;
  }

  private long countActiveElderlyMemberships() {
    Long count =
        jdbc.queryForObject(
            """
            SELECT COUNT(*) FROM care_memberships cm
            JOIN users u ON u.id = cm.user_id
            WHERE u.email = ? AND cm.status = 'ACTIVE' AND cm.deleted_at IS NULL
            """,
            Long.class,
            ElderlyDemoProvisioner.ELDERLY_EMAIL);
    return count == null ? 0 : count;
  }
}
