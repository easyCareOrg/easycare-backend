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
class SyncPushGuardFamilyChatTest {

  @Mock private NamedParameterJdbcTemplate namedJdbc;
  @Mock private JdbcTemplate rawJdbc;

  private SyncPushGuard guard;

  private final UUID elderlyId = UUID.randomUUID();
  private final UUID senderId = UUID.randomUUID();
  private final UUID otherUserId = UUID.randomUUID();
  private final UUID messageId = UUID.randomUUID();
  private final UUID membershipId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    guard = new SyncPushGuard(namedJdbc);
    lenient().when(namedJdbc.getJdbcTemplate()).thenReturn(rawJdbc);
    lenient()
        .when(rawJdbc.queryForObject(contains("clock_timestamp"), eq(Long.class)))
        .thenReturn(10_000L);
  }

  private UserPrincipal principalOf(UUID userId) {
    User user =
        User.builder()
            .firstName("Test")
            .lastName("User")
            .email("test@easycare.com")
            .passwordHash("hash")
            .role(Role.CAREGIVER)
            .build();
    user.setId(userId);
    return new UserPrincipal(user);
  }

  private Map<String, Object> membershipRow(UUID userId) {
    Map<String, Object> row = new HashMap<>();
    row.put("id", membershipId);
    row.put("elderly_id", elderlyId);
    row.put("user_id", userId);
    row.put("roles", "[\"CAREGIVER\"]");
    row.put("status", "ACTIVE");
    row.put("deleted_at", null);
    return row;
  }

  private void stubActiveMember(UUID userId) {
    when(namedJdbc.queryForList(contains("FROM elderlies WHERE id=:id"), anyMap()))
        .thenReturn(List.of(Map.of("family_coordinator_id", UUID.randomUUID())));
    when(namedJdbc.queryForList(
            contains("FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor"),
            anyMap()))
        .thenReturn(List.of(membershipRow(userId)));
  }

  @Test
  void permiteCrearMensajeAlMiembroActivoEmisor() {
    stubActiveMember(senderId);
    when(namedJdbc.queryForList(contains("FROM family_messages WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    Map<String, Object> payload = new HashMap<>();
    payload.put("id", messageId);
    payload.put("elderly_id", elderlyId);
    payload.put("sender_id", senderId);
    payload.put("body", "Hola familia");
    payload.put("content_type", "text");
    payload.put("media_url", null);

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of("family_messages", TableChanges.builder().created(List.of(payload)).build()));

    assertThatCode(() -> guard.validate(principalOf(senderId), request)).doesNotThrowAnyException();
  }

  @Test
  void rechazaMensajeConSenderAjeno() {
    stubActiveMember(senderId);
    when(namedJdbc.queryForList(contains("FROM family_messages WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    Map<String, Object> payload = new HashMap<>();
    payload.put("id", messageId);
    payload.put("elderly_id", elderlyId);
    payload.put("sender_id", otherUserId);
    payload.put("body", "Hola familia");
    payload.put("content_type", "text");

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of("family_messages", TableChanges.builder().created(List.of(payload)).build()));

    assertThatThrownBy(() -> guard.validate(principalOf(senderId), request))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void permiteCrearMensajeImagenSinCaptionConMedia() {
    stubActiveMember(senderId);
    when(namedJdbc.queryForList(contains("FROM family_messages WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    Map<String, Object> payload = new HashMap<>();
    payload.put("id", messageId);
    payload.put("elderly_id", elderlyId);
    payload.put("sender_id", senderId);
    payload.put("body", "");
    payload.put("content_type", "image");
    payload.put("media_url", "pending://local");
    payload.put("media_url_type", "LOCAL");

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of("family_messages", TableChanges.builder().created(List.of(payload)).build()));

    assertThatCode(() -> guard.validate(principalOf(senderId), request)).doesNotThrowAnyException();
  }

  @Test
  void rechazaMensajeTextoVacio() {
    stubActiveMember(senderId);
    when(namedJdbc.queryForList(contains("FROM family_messages WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    Map<String, Object> payload = new HashMap<>();
    payload.put("id", messageId);
    payload.put("elderly_id", elderlyId);
    payload.put("sender_id", senderId);
    payload.put("body", "   ");
    payload.put("content_type", "text");
    payload.put("media_url", null);

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of("family_messages", TableChanges.builder().created(List.of(payload)).build()));

    assertThatThrownBy(() -> guard.validate(principalOf(senderId), request))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void rechazaMensajeImagenSinMediaNiCaption() {
    stubActiveMember(senderId);
    when(namedJdbc.queryForList(contains("FROM family_messages WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    Map<String, Object> payload = new HashMap<>();
    payload.put("id", messageId);
    payload.put("elderly_id", elderlyId);
    payload.put("sender_id", senderId);
    payload.put("body", "");
    payload.put("content_type", "image");
    payload.put("media_url", null);

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of("family_messages", TableChanges.builder().created(List.of(payload)).build()));

    assertThatThrownBy(() -> guard.validate(principalOf(senderId), request))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void rechazaLecturaDeOtroUsuario() {
    stubActiveMember(senderId);
    when(namedJdbc.queryForList(contains("FROM family_message_reads WHERE id=:id"), anyMap()))
        .thenReturn(List.of());

    Map<String, Object> payload = new HashMap<>();
    payload.put("id", UUID.randomUUID());
    payload.put("message_id", messageId);
    payload.put("user_id", otherUserId);
    payload.put("elderly_id", elderlyId);
    payload.put("read_at", 1_700_000_000_000L);

    PushRequest request = new PushRequest();
    request.setLastPulledAt(1L);
    request.setChanges(
        Map.of("family_message_reads", TableChanges.builder().created(List.of(payload)).build()));

    assertThatThrownBy(() -> guard.validate(principalOf(senderId), request))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }
}
