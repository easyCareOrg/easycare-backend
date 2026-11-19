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
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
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
class SyncPushGuardCareMembershipTest {

  @Mock private NamedParameterJdbcTemplate namedJdbc;
  @Mock private JdbcTemplate rawJdbc;

  private SyncPushGuard guard;

  private final UUID elderlyId = UUID.randomUUID();
  private final UUID coordinatorId = UUID.randomUUID();
  private final UUID caregiverId = UUID.randomUUID();
  private final UUID coordMembershipId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    guard = new SyncPushGuard(namedJdbc);
    lenient().when(namedJdbc.getJdbcTemplate()).thenReturn(rawJdbc);
    lenient()
        .when(rawJdbc.queryForObject(contains("clock_timestamp"), eq(Long.class)))
        .thenReturn(10_000L);
  }

  private UserPrincipal principalOf(UUID userId, Role legacyRole) {
    User user =
        User.builder()
            .firstName("Test")
            .lastName("User")
            .email("test@easycare.com")
            .passwordHash("hash")
            .role(legacyRole)
            .build();
    user.setId(userId);
    return new UserPrincipal(user);
  }

  private Map<String, Object> existingCoordMembershipRow() {
    Map<String, Object> row = new HashMap<>();
    row.put("id", coordMembershipId);
    row.put("elderly_id", elderlyId);
    row.put("user_id", coordinatorId);
    row.put("roles", "[\"FAMILY_COORDINATOR\"]");
    row.put("status", "ACTIVE");
    row.put(
        "updated_at",
        Timestamp.valueOf(LocalDateTime.ofInstant(Instant.ofEpochMilli(1000), ZoneOffset.UTC)));
    row.put("deleted_at", null);
    return row;
  }

  @Test
  void permiteAlCoordinadorActivarDobleRolSobreSiMismo() {
    Map<String, Object> existingRow = existingCoordMembershipRow();
    Map<String, Object> userRow = new HashMap<>();
    userRow.put("id", coordinatorId);
    userRow.put("deleted_at", null);

    when(namedJdbc.queryForList(contains("FROM care_memberships WHERE id=:id"), anyMap()))
        .thenReturn(List.of(existingRow));
    when(namedJdbc.queryForList(contains("FROM elderlies WHERE id=:id"), anyMap()))
        .thenReturn(List.of(Map.of("family_coordinator_id", coordinatorId)));
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor"),
            anyMap()))
        .thenReturn(List.of(existingRow));
    when(namedJdbc.queryForList(contains("FROM users WHERE id=:id"), anyMap()))
        .thenReturn(List.of(userRow));
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id = :elderlyId FOR UPDATE"), anyMap()))
        .thenReturn(List.of(existingRow));

    Map<String, Object> updatedPayload =
        Map.of(
            "id", coordMembershipId.toString(),
            "elderly_id", elderlyId.toString(),
            "user_id", coordinatorId.toString(),
            "roles", "[\"CAREGIVER\",\"FAMILY_COORDINATOR\"]",
            "status", "ACTIVE");

    PushRequest request = new PushRequest();
    request.setLastPulledAt(5000L);
    TableChanges changes = TableChanges.empty();
    changes.setUpdated(List.of(updatedPayload));
    request.setChanges(Map.of("care_memberships", changes));

    assertThatCode(
            () -> guard.validate(principalOf(coordinatorId, Role.FAMILY_COORDINATOR), request))
        .doesNotThrowAnyException();
  }

  @Test
  void impideQueElUnicoCoordinadorSeQuiteSuRolDeCoordinador() {
    Map<String, Object> existingRow = existingCoordMembershipRow();
    Map<String, Object> userRow = new HashMap<>();
    userRow.put("id", coordinatorId);
    userRow.put("deleted_at", null);

    when(namedJdbc.queryForList(contains("FROM care_memberships WHERE id=:id"), anyMap()))
        .thenReturn(List.of(existingRow));
    when(namedJdbc.queryForList(contains("FROM elderlies WHERE id=:id"), anyMap()))
        .thenReturn(List.of(Map.of("family_coordinator_id", coordinatorId)));
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor"),
            anyMap()))
        .thenReturn(List.of(existingRow));
    when(namedJdbc.queryForList(contains("FROM users WHERE id=:id"), anyMap()))
        .thenReturn(List.of(userRow));
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id = :elderlyId FOR UPDATE"), anyMap()))
        .thenReturn(List.of(existingRow));

    Map<String, Object> orphanPayload =
        Map.of(
            "id", coordMembershipId.toString(),
            "elderly_id", elderlyId.toString(),
            "user_id", coordinatorId.toString(),
            "roles", "[\"CAREGIVER\"]",
            "status", "ACTIVE");

    PushRequest request = new PushRequest();
    request.setLastPulledAt(5000L);
    TableChanges changes = TableChanges.empty();
    changes.setUpdated(List.of(orphanPayload));
    request.setChanges(Map.of("care_memberships", changes));

    assertThatThrownBy(
            () -> guard.validate(principalOf(coordinatorId, Role.FAMILY_COORDINATOR), request))
        .isInstanceOf(ResponseStatusException.class)
        .satisfies(
            ex -> {
              ResponseStatusException rse = (ResponseStatusException) ex;
              org.assertj.core.api.Assertions.assertThat(rse.getStatusCode())
                  .isEqualTo(HttpStatus.BAD_REQUEST);
              org.assertj.core.api.Assertions.assertThat(rse.getReason())
                  .containsIgnoringCase("coordinador familiar activo");
            });
  }

  @Test
  void rechazaLastPulledAtFuturoRespectoAlRelojDb() {
    PushRequest request = new PushRequest();
    // DB clock stubbed at 10_000; tolerance is +1000 → 11_001 must be rejected.
    request.setLastPulledAt(11_001L);
    request.setChanges(Map.of());

    assertThatThrownBy(
            () -> guard.validate(principalOf(coordinatorId, Role.FAMILY_COORDINATOR), request))
        .isInstanceOf(ResponseStatusException.class)
        .satisfies(
            ex -> {
              ResponseStatusException rse = (ResponseStatusException) ex;
              org.assertj.core.api.Assertions.assertThat(rse.getStatusCode())
                  .isEqualTo(HttpStatus.BAD_REQUEST);
              org.assertj.core.api.Assertions.assertThat(rse.getReason())
                  .containsIgnoringCase("lastPulledAt");
            });
  }

  @Test
  void rechazaModificacionDeMembresiasPorUnCuidadorSinPermisoDeCoordinacion() {
    Map<String, Object> caregiverRow = new HashMap<>();
    caregiverRow.put("id", UUID.randomUUID());
    caregiverRow.put("elderly_id", elderlyId);
    caregiverRow.put("user_id", caregiverId);
    caregiverRow.put("roles", "[\"CAREGIVER\"]");
    caregiverRow.put("status", "ACTIVE");
    caregiverRow.put(
        "updated_at",
        Timestamp.valueOf(LocalDateTime.ofInstant(Instant.ofEpochMilli(1000), ZoneOffset.UTC)));
    caregiverRow.put("deleted_at", null);

    when(namedJdbc.queryForList(contains("FROM care_memberships WHERE id=:id"), anyMap()))
        .thenReturn(List.of(caregiverRow));
    when(namedJdbc.queryForList(contains("FROM elderlies WHERE id=:id"), anyMap()))
        .thenReturn(List.of(Map.of("family_coordinator_id", coordinatorId)));
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor"),
            anyMap()))
        .thenReturn(List.of(caregiverRow));

    Map<String, Object> selfPromotionPayload =
        Map.of(
            "id", caregiverRow.get("id").toString(),
            "elderly_id", elderlyId.toString(),
            "user_id", caregiverId.toString(),
            "roles", "[\"CAREGIVER\",\"FAMILY_COORDINATOR\"]",
            "status", "ACTIVE");

    PushRequest request = new PushRequest();
    request.setLastPulledAt(5000L);
    TableChanges changes = TableChanges.empty();
    changes.setUpdated(List.of(selfPromotionPayload));
    request.setChanges(Map.of("care_memberships", changes));

    assertThatThrownBy(() -> guard.validate(principalOf(caregiverId, Role.CAREGIVER), request))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }
}
