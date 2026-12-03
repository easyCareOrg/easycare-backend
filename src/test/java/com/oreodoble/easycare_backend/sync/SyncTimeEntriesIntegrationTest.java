package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import com.oreodoble.easycare_backend.security.JwtService;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.CareMembershipService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SyncTimeEntriesIntegrationTest {

  @Value("${local.server.port}")
  private int port;

  @Autowired private UserRepository users;
  @Autowired private ElderlyRepository elderlies;
  @Autowired private JwtService jwt;
  @Autowired private CareMembershipService careMembershipService;
  @Autowired private NamedParameterJdbcTemplate jdbc;

  private final List<UUID> userIds = new ArrayList<>();
  private final List<UUID> elderlyIds = new ArrayList<>();
  private UUID elderlyA;
  private UUID elderlyB;
  private UUID coordinatorAId;
  private UUID coordinatorBId;
  private UUID caregiver1Id;
  private UUID caregiver2Id;
  private UUID elderlyAccountId;
  private UUID outsiderId;
  private String token;

  @BeforeEach
  void setUp() {
    User coordA = user(Role.FAMILY_COORDINATOR);
    User coordB = user(Role.FAMILY_COORDINATOR);
    User cg1 = user(Role.CAREGIVER);
    User cg2 = user(Role.CAREGIVER);
    User elderlyUser = user(Role.ELDERLY);
    User outsider = user(Role.CAREGIVER);

    coordinatorAId = coordA.getId();
    coordinatorBId = coordB.getId();
    caregiver1Id = cg1.getId();
    caregiver2Id = cg2.getId();
    elderlyAccountId = elderlyUser.getId();
    outsiderId = outsider.getId();

    elderlyA = elderly(coordA);
    elderlyB = elderly(coordB);

    careMembershipService.upsertMembership(
        elderlyA, coordinatorAId, MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));
    careMembershipService.upsertMembership(
        elderlyA, caregiver1Id, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderlyA, caregiver2Id, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderlyA, elderlyAccountId, MembershipStatus.ACTIVE, Set.of(Role.ELDERLY));

    careMembershipService.upsertMembership(
        elderlyB, coordinatorBId, MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));
    careMembershipService.upsertMembership(
        elderlyB, caregiver1Id, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));

    useToken(caregiver1Id);
  }

  @AfterEach
  void cleanUp() {
    var params = Map.of("ids", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM time_entries WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void caregiverClocksInAndOutPreservingExactUtcTimestamps() throws Exception {
    long now = System.currentTimeMillis();
    long clockIn = now - 3_600_000L;
    long clockOut = now - 60_000L;
    UUID entryId = UUID.randomUUID();

    var createRes =
        push(
            "created",
            timeEntryJson(entryId, elderlyA, caregiver1Id, clockIn, null, "OPEN", null, null));
    assertThat(createRes.statusCode()).isEqualTo(200);

    Map<String, Object> openPulled = pulledById(entryId);
    assertThat(openPulled.get("status")).isEqualTo("OPEN");
    assertThat(((Number) openPulled.get("clock_in_at")).longValue()).isEqualTo(clockIn);
    assertThat(openPulled.get("clock_out_at")).isNull();

    var closeRes =
        push(
            "updated",
            timeEntryJson(
                entryId, elderlyA, caregiver1Id, clockIn, clockOut, "CLOSED", null, null));
    assertThat(closeRes.statusCode()).isEqualTo(200);

    Map<String, Object> closedPulled = pulledById(entryId);
    assertThat(closedPulled.get("status")).isEqualTo("CLOSED");
    assertThat(((Number) closedPulled.get("clock_out_at")).longValue()).isEqualTo(clockOut);
  }

  @Test
  void acceptsOfflineClosedAndOverdueCorrectedAndBlocksDeletes() throws Exception {
    long now = System.currentTimeMillis();
    long closedIdIn = now - 7_200_000L;
    long closedIdOut = now - 1_800_000L;
    UUID offlineClosedId = UUID.randomUUID();

    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        offlineClosedId,
                        elderlyA,
                        caregiver1Id,
                        closedIdIn,
                        closedIdOut,
                        "CLOSED",
                        null,
                        null))
                .statusCode())
        .isEqualTo(200);

    long overdueIn = now - (14L * 3_600_000L);
    long overdueOut = now - (10L * 3_600_000L);
    UUID correctedId = UUID.randomUUID();
    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        correctedId,
                        elderlyA,
                        caregiver1Id,
                        overdueIn,
                        overdueOut,
                        "CORRECTED",
                        "Olvidé fichar la salida al terminar la guardia",
                        now - 1_000L))
                .statusCode())
        .isEqualTo(200);

    var deleteRes =
        post(
            "/api/sync/push",
            "{\"lastPulledAt\":"
                + pullTimestamp()
                + ",\"changes\":{\"time_entries\":{\"deleted\":[\""
                + offlineClosedId
                + "\"]}}}");
    assertThat(deleteRes.statusCode()).isEqualTo(400);
    assertThat(count(offlineClosedId)).isEqualTo(1);
  }

  @Test
  void enforcesCaregiverRoleForWritesAndPullIsolationAcrossRolesAndCircles() throws Exception {
    long now = System.currentTimeMillis();
    UUID idCg1A = UUID.randomUUID();
    UUID idCg2A = UUID.randomUUID();
    UUID idCg1B = UUID.randomUUID();

    useToken(caregiver1Id);
    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        idCg1A,
                        elderlyA,
                        caregiver1Id,
                        now - 7_200_000L,
                        now - 3_600_000L,
                        "CLOSED",
                        null,
                        null))
                .statusCode())
        .isEqualTo(200);

    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        idCg1B,
                        elderlyB,
                        caregiver1Id,
                        now - 3_500_000L,
                        now - 1_800_000L,
                        "CLOSED",
                        null,
                        null))
                .statusCode())
        .isEqualTo(200);

    useToken(caregiver2Id);
    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        idCg2A,
                        elderlyA,
                        caregiver2Id,
                        now - 3_600_000L,
                        now - 600_000L,
                        "CLOSED",
                        null,
                        null))
                .statusCode())
        .isEqualTo(200);

    // Caregiver 1 only sees own entries (A and B), never caregiver 2's entry.
    useToken(caregiver1Id);
    List<String> cg1Pulled = pulledIds();
    assertThat(cg1Pulled).containsExactlyInAnyOrder(idCg1A.toString(), idCg1B.toString());

    // Caregiver 2 only sees own entry in A.
    useToken(caregiver2Id);
    assertThat(pulledIds()).containsExactly(idCg2A.toString());

    // Coordinator A sees both caregivers in A, never B.
    useToken(coordinatorAId);
    assertThat(pulledIds()).containsExactlyInAnyOrder(idCg1A.toString(), idCg2A.toString());

    // Coordinator B sees only B.
    useToken(coordinatorBId);
    assertThat(pulledIds()).containsExactly(idCg1B.toString());

    // Coordinator without CAREGIVER role cannot clock in (403).
    UUID forbiddenId = UUID.randomUUID();
    useToken(coordinatorAId);
    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        forbiddenId,
                        elderlyA,
                        coordinatorAId,
                        now - 10_000L,
                        null,
                        "OPEN",
                        null,
                        null))
                .statusCode())
        .isEqualTo(403);

    // Outsider cannot push (404).
    useToken(outsiderId);
    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        UUID.randomUUID(),
                        elderlyA,
                        outsiderId,
                        now - 10_000L,
                        null,
                        "OPEN",
                        null,
                        null))
                .statusCode())
        .isEqualTo(404);

    // Elderly profile does not receive time_entries and cannot push.
    useToken(elderlyAccountId);
    var elderlyPull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> elderlyRows =
        JsonPath.read(elderlyPull.body(), "$.data.changes.time_entries.created");
    assertThat(elderlyRows).isEmpty();
    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        UUID.randomUUID(),
                        elderlyA,
                        elderlyAccountId,
                        now - 10_000L,
                        null,
                        "OPEN",
                        null,
                        null))
                .statusCode())
        .isEqualTo(404);
  }

  @Test
  void rejectsSecondConcurrentOpenWith409AndAllowsClosePlusNewOpenInSameBatch() throws Exception {
    long now = System.currentTimeMillis();
    UUID openA = UUID.randomUUID();
    UUID duplicateOpenB = UUID.randomUUID();
    UUID nextOpenB = UUID.randomUUID();

    useToken(caregiver1Id);
    assertThat(
            push(
                    "created",
                    timeEntryJson(
                        openA, elderlyA, caregiver1Id, now - 600_000L, null, "OPEN", null, null))
                .statusCode())
        .isEqualTo(200);

    // Second device offline tries to open in circle B while openA is still OPEN.
    var conflictRes =
        push(
            "created",
            timeEntryJson(
                duplicateOpenB, elderlyB, caregiver1Id, now - 60_000L, null, "OPEN", null, null));
    assertThat(conflictRes.statusCode()).isEqualTo(409);
    assertThat(conflictRes.body()).contains("ALREADY_OPEN");
    assertThat(conflictRes.body()).contains(openA.toString());
    assertThat(count(duplicateOpenB)).isZero();

    // Closing openA and opening nextOpenB in the same batch succeeds without hitting partial index.
    long ts = pullTimestamp();
    String closeOld =
        timeEntryJson(
            openA, elderlyA, caregiver1Id, now - 600_000L, now - 120_000L, "CLOSED", null, null);
    String openNew =
        timeEntryJson(nextOpenB, elderlyB, caregiver1Id, now - 60_000L, null, "OPEN", null, null);
    var batchRes =
        post(
            "/api/sync/push",
            "{\"lastPulledAt\":"
                + ts
                + ",\"changes\":{\"time_entries\":{\"created\":["
                + openNew
                + "],\"updated\":["
                + closeOld
                + "]}}}");
    assertThat(batchRes.statusCode()).isEqualTo(200);
    assertThat(pulledIds()).containsExactlyInAnyOrder(openA.toString(), nextOpenB.toString());
  }

  private void useToken(UUID userId) {
    token = jwt.generateToken(new UserPrincipal(users.findById(userId).orElseThrow()));
  }

  private User user(Role role) {
    User user =
        users.save(
            User.builder()
                .firstName("Time")
                .lastName("Tester")
                .email(UUID.randomUUID() + "@time.test")
                .passwordHash("no-login")
                .role(role)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private UUID elderly(User owner) {
    Elderly saved =
        elderlies.save(
            Elderly.builder().firstName("Mayor").lastName("Test").familyCoordinator(owner).build());
    elderlyIds.add(saved.getId());
    return saved.getId();
  }

  private int count(UUID id) {
    Integer total =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM time_entries WHERE id=:id", Map.of("id", id), Integer.class);
    return total == null ? 0 : total;
  }

  private List<String> pulledIds() throws Exception {
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    assertThat(pull.statusCode()).isEqualTo(200);
    List<Map<String, Object>> created =
        JsonPath.read(pull.body(), "$.data.changes.time_entries.created");
    return created.stream().map(r -> String.valueOf(r.get("id"))).toList();
  }

  private Map<String, Object> pulledById(UUID id) throws Exception {
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> created =
        JsonPath.read(pull.body(), "$.data.changes.time_entries.created");
    return created.stream()
        .filter(r -> id.toString().equals(r.get("id")))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Fichaje no devuelto por el pull: " + id));
  }

  private String timeEntryJson(
      UUID id,
      UUID elderlyId,
      UUID caregiverId,
      long clockInAt,
      Long clockOutAt,
      String status,
      String reason,
      Long correctedAt) {
    String outJson = clockOutAt == null ? "null" : String.valueOf(clockOutAt);
    String reasonJson = reason == null ? "null" : "\"" + reason + "\"";
    String correctedJson = correctedAt == null ? "null" : String.valueOf(correctedAt);
    return "{\"id\":\""
        + id
        + "\",\"elderly_id\":\""
        + elderlyId
        + "\",\"caregiver_id\":\""
        + caregiverId
        + "\",\"clock_in_at\":"
        + clockInAt
        + ",\"clock_out_at\":"
        + outJson
        + ",\"status\":\""
        + status
        + "\",\"correction_reason\":"
        + reasonJson
        + ",\"corrected_at\":"
        + correctedJson
        + "}";
  }

  private HttpResponse<String> push(String operation, String records) throws Exception {
    return post(
        "/api/sync/push",
        "{\"lastPulledAt\":"
            + pullTimestamp()
            + ",\"changes\":{\"time_entries\":{\""
            + operation
            + "\":["
            + records
            + "]}}}");
  }

  private long pullTimestamp() throws Exception {
    return ((Number) JsonPath.read(post("/api/sync/pull", "{}").body(), "$.data.timestamp"))
        .longValue();
  }

  private HttpResponse<String> post(String path, String body) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
  }
}
