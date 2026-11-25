package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.sync.dto.PushRequest;
import com.oreodoble.easycare_backend.sync.dto.TableChanges;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class SyncPushGuardPrescriptionScanTest {

  @Mock private NamedParameterJdbcTemplate namedJdbc;
  @Mock private JdbcTemplate rawJdbc;

  private SyncPushGuard guard;

  private final UUID elderlyId = UUID.randomUUID();
  private final UUID coordinatorId = UUID.randomUUID();
  private final UUID caregiverId = UUID.randomUUID();
  private final UUID scanId = UUID.randomUUID();
  private final UUID membershipId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    guard = new SyncPushGuard(namedJdbc);
    lenient().when(namedJdbc.getJdbcTemplate()).thenReturn(rawJdbc);
    lenient()
        .when(rawJdbc.queryForObject(contains("clock_timestamp"), eq(Long.class)))
        .thenReturn(10_000L);
  }

  private UserPrincipal principalOf(UUID userId, Role role) {
    User user =
        User.builder()
            .firstName("Test")
            .lastName("User")
            .email("test@easycare.com")
            .passwordHash("hash")
            .role(role)
            .build();
    user.setId(userId);
    return new UserPrincipal(user);
  }

  private Map<String, Object> membershipRow(UUID userId, String rolesJson) {
    Map<String, Object> row = new HashMap<>();
    row.put("id", membershipId);
    row.put("elderly_id", elderlyId);
    row.put("user_id", userId);
    row.put("roles", rolesJson);
    row.put("status", "ACTIVE");
    row.put("deleted_at", null);
    return row;
  }

  private void stubElderly() {
    when(namedJdbc.queryForList(contains("FROM elderlies WHERE id=:id"), anyMap()))
        .thenReturn(List.of(Map.of("family_coordinator_id", coordinatorId)));
  }

  private void stubMembership(UUID userId, String rolesJson) {
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor"),
            anyMap()))
        .thenReturn(List.of(membershipRow(userId, rolesJson)));
  }

  private Map<String, Object> scanPayload(UUID actorId) {
    Map<String, Object> payload = new HashMap<>();
    payload.put("id", scanId);
    payload.put("elderly_id", elderlyId);
    payload.put("coordinator_id", actorId);
    payload.put("image_url", "pending://local");
    payload.put("url_type", "LOCAL");
    payload.put("processing_status", "PENDING");
    payload.put("scanned_at", 1_700_000_000_000L);
    return payload;
  }

  @Test
  void permiteCrearEscaneoAlCoordinador() {
    stubElderly();
    stubMembership(coordinatorId, "[\"FAMILY_COORDINATOR\"]");
    when(namedJdbc.queryForList(contains("FROM prescription_scans WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of(
            "prescription_scans",
            TableChanges.builder().created(List.of(scanPayload(coordinatorId))).build()));

    assertThatCode(
            () -> guard.validate(principalOf(coordinatorId, Role.FAMILY_COORDINATOR), request))
        .doesNotThrowAnyException();
  }

  @Test
  void rechazaEscaneoDelCuidador_ownerOnly() {
    stubElderly();
    stubMembership(caregiverId, "[\"CAREGIVER\"]");
    when(namedJdbc.queryForList(contains("FROM prescription_scans WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of(
            "prescription_scans",
            TableChanges.builder().created(List.of(scanPayload(caregiverId))).build()));

    assertThatThrownBy(() -> guard.validate(principalOf(caregiverId, Role.CAREGIVER), request))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void permiteEscaneoConMembresiaSoftDeleted_usaLegacyCoordinator() {
    stubElderly();
    Map<String, Object> tombstone = membershipRow(coordinatorId, "[\"FAMILY_COORDINATOR\"]");
    tombstone.put("deleted_at", java.time.LocalDateTime.now());
    tombstone.put("status", "REVOKED");
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor"),
            anyMap()))
        .thenReturn(List.of(tombstone));
    when(namedJdbc.queryForList(contains("FROM prescription_scans WHERE id=:id"), anyMap()))
        .thenReturn(List.of());
    when(namedJdbc.queryForList(contains("FROM caregiver_assignments WHERE"), anyMap()))
        .thenReturn(List.of());

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of(
            "prescription_scans",
            TableChanges.builder().created(List.of(scanPayload(coordinatorId))).build()));

    assertThatCode(
            () -> guard.validate(principalOf(coordinatorId, Role.FAMILY_COORDINATOR), request))
        .doesNotThrowAnyException();
  }
}
