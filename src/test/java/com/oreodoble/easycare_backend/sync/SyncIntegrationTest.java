package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import com.oreodoble.easycare_backend.repository.RoutineRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import com.oreodoble.easycare_backend.security.JwtService;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.CareMembershipService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SyncIntegrationTest {
  @Value("${local.server.port}")
  private int port;

  @Autowired private UserRepository users;
  @Autowired private ElderlyRepository elderlies;
  @Autowired private JwtService jwt;
  @Autowired private RoutineRepository routines;
  @Autowired private CareMembershipService careMembershipService;
  @Autowired private NamedParameterJdbcTemplate jdbc;
  @Autowired private SyncBackfill backfill;
  private final List<UUID> userIds = new ArrayList<>();
  private final List<UUID> elderlyIds = new ArrayList<>();
  private UUID elderly;
  private UUID otherElderly;
  private String token;

  @BeforeEach
  void setUp() {
    User owner = user();
    User other = user();
    elderly = elderly(owner);
    otherElderly = elderly(other);
    token = jwt.generateToken(new UserPrincipal(owner));
  }

  @AfterEach
  void cleanUp() {
    var params = Map.of("ids", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM daily_tasks WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM routines WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM log_entries WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_shifts WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void incrementalPullDoesNotRepeatUnchangedRecordsOrShiftUtcTimes() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(
            push("routines", "created", routine(id, elderly, "DAILY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    var first = post("/api/sync/pull", "{}");
    long cursor = ((Number) JsonPath.read(first.body(), "$.data.timestamp")).longValue();
    List<Map<String, Object>> created =
        JsonPath.read(first.body(), "$.data.changes.routines.created");
    var record =
        created.stream().filter(r -> id.toString().equals(r.get("id"))).findFirst().orElseThrow();
    assertThat(((Number) record.get("updated_at")).longValue()).isLessThanOrEqualTo(cursor);
    Map<String, Map<String, List<Object>>> changes =
        JsonPath.read(
            post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}").body(), "$.data.changes");
    changes
        .values()
        .forEach(table -> table.values().forEach(records -> assertThat(records).isEmpty()));
  }

  @Test
  void fieldsNullAndOlderClientsRoundTrip() throws Exception {
    UUID id = UUID.randomUUID();
    var created =
        push(
            "routines",
            "created",
            routine(
                id,
                elderly,
                "WEEKLY",
                ",\"week_days\":\"1,3,5\",\"start_date\":\"2026-10-01\",\"end_date\":null"),
            pullTimestamp());
    assertThat(created.statusCode()).isEqualTo(200);
    assertThat(row(id).get("week_days")).isEqualTo("1,3,5");
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> rows = JsonPath.read(pull.body(), "$.data.changes.routines.created");
    assertThat(rows)
        .anySatisfy(
            r -> {
              assertThat(r.get("id")).isEqualTo(id.toString());
              assertThat(r.get("week_days")).isEqualTo("1,3,5");
              assertThat(r.get("start_date")).isEqualTo("2026-10-01");
            });
    assertThat(
            push("routines", "updated", routine(id, elderly, "WEEKLY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    assertThat(row(id).get("week_days")).isEqualTo("1,3,5");
    assertThat(
            push(
                    "routines",
                    "updated",
                    routine(
                        id,
                        elderly,
                        "MONTHLY",
                        ",\"week_days\":null,\"month_day\":null,\"is_end_of_month\":true"),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    assertThat(row(id).get("week_days")).isNull();
    assertThat(row(id).get("is_end_of_month")).isEqualTo(true);
  }

  @Test
  void conflictRollsBackWholeBatchAndIgnoresClientClock() throws Exception {
    UUID first = UUID.randomUUID();
    assertThat(
            push(
                    "routines",
                    "created",
                    routine(first, elderly, "DAILY", ",\"updated_at\":9999999999999"),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    var changedAt =
        ((java.sql.Timestamp) row(first).get("updated_at"))
            .toLocalDateTime()
            .toInstant(java.time.ZoneOffset.UTC);
    assertThat(changedAt).isBefore(Instant.now().plusSeconds(10));
    long cursor = pullTimestamp();
    jdbc.update(
        "UPDATE routines SET title='Servidor',updated_at=(CURRENT_TIMESTAMP + interval '2 milliseconds') WHERE id=:id",
        Map.of("id", first));
    UUID second = UUID.randomUUID();
    var response =
        push(
            "routines",
            "updated",
            routine(first, elderly, "DAILY", "") + "," + routine(second, elderly, "DAILY", ""),
            cursor);
    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<String>read(response.body(), "$.data.conflicts[0].id"))
        .isEqualTo(first.toString());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM routines WHERE id=:id", Map.of("id", second), Integer.class))
        .isZero();
    assertThat(row(first).get("title")).isEqualTo("Servidor");
  }

  @Test
  void foreignFamilyAndIdentityWritesAreRejected() throws Exception {
    assertThat(
            push(
                    "routines",
                    "created",
                    routine(UUID.randomUUID(), otherElderly, "DAILY", ""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(404);
    assertThat(
            push(
                    "users",
                    "updated",
                    "{\"id\":\"" + userIds.getFirst() + "\",\"role\":\"FAMILY_COORDINATOR\"}",
                    pullTimestamp())
                .statusCode())
        .isEqualTo(403);
    assertThat(push("not_a_table", "created", "{}", pullTimestamp()).statusCode()).isEqualTo(400);
  }

  @Test
  void deletesAreIncrementalIdempotentAndCannotResurrect() throws Exception {
    UUID id = UUID.randomUUID();
    String body = routine(id, elderly, "DAILY", "");
    assertThat(push("routines", "created", body, pullTimestamp()).statusCode()).isEqualTo(200);
    long cursor = pullTimestamp();
    String delete =
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"routines\":{\"deleted\":[\""
            + id
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(JsonPath.<List<String>>read(pull.body(), "$.data.changes.routines.deleted"))
        .contains(id.toString());
    var resurrection = push("routines", "updated", body, pullTimestamp());
    assertThat(resurrection.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<Boolean>read(resurrection.body(), "$.data.conflicts[0].deleted")).isTrue();
  }

  @Test
  void concurrentRetriesNeverDuplicateAClientId() throws Exception {
    UUID id = UUID.randomUUID();
    long cursor = pullTimestamp();
    try (var pool = Executors.newFixedThreadPool(2)) {
      var first =
          pool.submit(() -> push("routines", "created", routine(id, elderly, "DAILY", ""), cursor));
      var second =
          pool.submit(() -> push("routines", "created", routine(id, elderly, "DAILY", ""), cursor));
      assertThat(List.of(first.get().statusCode(), second.get().statusCode()))
          .contains(200)
          .allMatch(code -> code == 200 || code == 409);
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM routines WHERE id=:id", Map.of("id", id), Integer.class))
        .isEqualTo(1);
    assertThat(
            push("routines", "created", routine(id, elderly, "DAILY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void backfillPreservesConfiguredRulesAndIsIdempotent() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(
            push("routines", "created", routine(id, elderly, "WEEKLY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    // Simulate a database upgraded from the previous schema, before its one-time repair.
    jdbc.update(
        "DELETE FROM sync_data_migrations WHERE migration_key = :key",
        Map.of("key", "ut852-recurrence-v1"));
    backfill.run(null);
    Map<String, Object> first = row(id);
    assertThat(first.get("week_days")).isNotNull();
    assertThat(first.get("start_date")).isNotNull();
    backfill.run(null);
    assertThat(row(id).get("updated_at")).isEqualTo(first.get("updated_at"));
    assertThat(
            push(
                    "routines",
                    "updated",
                    routine(id, elderly, "WEEKLY", ",\"start_date\":null,\"week_days\":null"),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    Map<String, Object> cleared = row(id);
    backfill.run(null);
    assertThat(row(id).get("start_date")).isNull();
    assertThat(row(id).get("week_days")).isNull();
    assertThat(row(id).get("updated_at")).isEqualTo(cleared.get("updated_at"));
  }

  @Test
  void taskTitleRoundTripsAndRelationsCannotCrossFamilies() throws Exception {
    UUID routineId = UUID.randomUUID();
    assertThat(
            push("routines", "created", routine(routineId, elderly, "DAILY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    UUID taskId = UUID.randomUUID();
    String task =
        """
        {"id":"%s","elderly_id":"%s","routine_id":"%s","caregiver_id":null,
         "title":"Título histórico","scheduled_date":"2026-10-27","status":"PENDING",
         "completed_at":null,"notes":null}
        """
            .formatted(taskId, elderly, routineId);
    assertThat(push("daily_tasks", "created", task, pullTimestamp()).statusCode()).isEqualTo(200);
    List<Map<String, Object>> tasks =
        JsonPath.read(post("/api/sync/pull", "{}").body(), "$.data.changes.daily_tasks.created");
    assertThat(tasks)
        .anySatisfy(
            record -> {
              assertThat(record.get("id")).isEqualTo(taskId.toString());
              assertThat(record.get("title")).isEqualTo("Título histórico");
            });
    String otherToken =
        jwt.generateToken(new UserPrincipal(users.findById(userIds.get(1)).orElseThrow()));
    String originalToken = token;
    token = otherToken;
    UUID foreignRoutine = UUID.randomUUID();
    assertThat(
            push(
                    "routines",
                    "created",
                    routine(foreignRoutine, otherElderly, "DAILY", ""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    token = originalToken;
    String foreignLink =
        task.replace(taskId.toString(), UUID.randomUUID().toString())
            .replace(routineId.toString(), foreignRoutine.toString());
    assertThat(push("daily_tasks", "created", foreignLink, pullTimestamp()).statusCode())
        .isEqualTo(404);
  }

  @Test
  void assignedCaregiverCanWriteOwnClinicalRecordButCannotChangeRoutinesOrImpersonate()
      throws Exception {
    User caregiver = user();
    caregiver.setRole(Role.CAREGIVER);
    users.save(caregiver);
    jdbc.update(
        "INSERT INTO caregiver_assignments(id,elderly_id,caregiver_id,status,created_at,updated_at) VALUES(:id,:elderly,:caregiver,'ACTIVE',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
        Map.of("id", UUID.randomUUID(), "elderly", elderly, "caregiver", caregiver.getId()));
    token = jwt.generateToken(new UserPrincipal(caregiver));
    String log =
        """
        {"id":"%s","elderly_id":"%s","caregiver_id":"%s","category":"GENERAL",
         "notes":"Observación","recorded_at":1000,"raw_audio_transcript":null}
        """
            .formatted(UUID.randomUUID(), elderly, caregiver.getId());
    assertThat(push("log_entries", "created", log, pullTimestamp()).statusCode()).isEqualTo(200);
    assertThat(
            push(
                    "routines",
                    "created",
                    routine(UUID.randomUUID(), elderly, "DAILY", ""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(404);
    String impersonation = log.replace(caregiver.getId().toString(), userIds.getFirst().toString());
    assertThat(push("log_entries", "updated", impersonation, pullTimestamp()).statusCode())
        .isEqualTo(404);
  }

  @Test
  void repositoryDeletionIsVisibleInIncrementalPull() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(
            push("routines", "created", routine(id, elderly, "DAILY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    long cursor = pullTimestamp();
    routines.deleteById(id);
    assertThat(
            JsonPath.<List<String>>read(
                post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}").body(),
                "$.data.changes.routines.deleted"))
        .contains(id.toString());
  }

  @Test
  void pullIncludesActiveCareMembershipsAndRejectsDirectClientWritesToMemberships()
      throws Exception {
    var pull = post("/api/sync/pull", "{}");
    List<Map<String, Object>> memberships =
        JsonPath.read(pull.body(), "$.data.changes.care_memberships.created");
    assertThat(memberships)
        .anySatisfy(
            m -> {
              assertThat(m.get("elderly_id")).isEqualTo(elderly.toString());
              assertThat(m.get("user_id")).isEqualTo(userIds.getFirst().toString());
              assertThat(m.get("status")).isEqualTo("ACTIVE");
              assertThat(m.get("roles").toString()).contains("FAMILY_COORDINATOR");
            });

    String forgedMembership =
        """
        {"id":"%s","elderly_id":"%s","user_id":"%s","roles":"[\\"FAMILY_COORDINATOR\\"]","status":"ACTIVE"}
        """
            .formatted(UUID.randomUUID(), otherElderly, userIds.getFirst());
    assertThat(push("care_memberships", "created", forgedMembership, pullTimestamp()).statusCode())
        .isEqualTo(404);

    User caregiver = user();
    caregiver.setRole(Role.CAREGIVER);
    users.save(caregiver);
    careMembershipService.upsertMembership(
        elderly, caregiver.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    String caregiverToken = jwt.generateToken(new UserPrincipal(caregiver));
    String savedToken = token;
    try {
      token = caregiverToken;
      String unauthorizedUpgrade =
          """
          {"id":"%s","elderly_id":"%s","user_id":"%s","roles":"[\\"CAREGIVER\\",\\"FAMILY_COORDINATOR\\"]","status":"ACTIVE"}
          """
              .formatted(UUID.randomUUID(), elderly, caregiver.getId());
      assertThat(
              push("care_memberships", "created", unauthorizedUpgrade, pullTimestamp())
                  .statusCode())
          .isEqualTo(404);
    } finally {
      token = savedToken;
    }
  }

  @Test
  void revokedMembershipInjectsElderlyAndChildEntitiesIntoIncrementalPullDeleted()
      throws Exception {
    UUID routineId = UUID.randomUUID();
    assertThat(
            push("routines", "created", routine(routineId, elderly, "DAILY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    User caregiver = user();
    caregiver.setRole(Role.CAREGIVER);
    users.save(caregiver);
    careMembershipService.upsertMembership(
        elderly, caregiver.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));

    token = jwt.generateToken(new UserPrincipal(caregiver));
    var initialPull = post("/api/sync/pull", "{}");
    long cursor = ((Number) JsonPath.read(initialPull.body(), "$.data.timestamp")).longValue();
    assertThat(
            JsonPath.<List<String>>read(
                initialPull.body(), "$.data.changes.elderlies.created[*].id"))
        .contains(elderly.toString());
    assertThat(
            JsonPath.<List<String>>read(
                initialPull.body(), "$.data.changes.routines.created[*].id"))
        .contains(routineId.toString());

    // Revoke membership and advance its updated_at slightly after cursor
    jdbc.update(
        "UPDATE care_memberships SET status = 'REVOKED', updated_at = (CURRENT_TIMESTAMP + interval '5 milliseconds') WHERE elderly_id = :elderly AND user_id = :user",
        Map.of("elderly", elderly, "user", caregiver.getId()));

    var incrementalPull = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(
            JsonPath.<List<String>>read(incrementalPull.body(), "$.data.changes.elderlies.deleted"))
        .contains(elderly.toString());
    assertThat(
            JsonPath.<List<String>>read(incrementalPull.body(), "$.data.changes.routines.deleted"))
        .contains(routineId.toString());
  }

  @Test
  void dualRoleMembershipAllowsCaregiverUserToPushRoutinesAndLogs() throws Exception {
    User dualUser = user();
    dualUser.setRole(Role.CAREGIVER);
    users.save(dualUser);
    careMembershipService.upsertMembership(
        elderly,
        dualUser.getId(),
        MembershipStatus.ACTIVE,
        Set.of(Role.CAREGIVER, Role.FAMILY_COORDINATOR));

    token = jwt.generateToken(new UserPrincipal(dualUser));
    UUID routineId = UUID.randomUUID();
    assertThat(
            push("routines", "created", routine(routineId, elderly, "DAILY", ""), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    String log =
        """
        {"id":"%s","elderly_id":"%s","caregiver_id":"%s","category":"GENERAL",
         "notes":"Doble rol","recorded_at":1000,"raw_audio_transcript":null}
        """
            .formatted(UUID.randomUUID(), elderly, dualUser.getId());
    assertThat(push("log_entries", "created", log, pullTimestamp()).statusCode()).isEqualTo(200);
  }

  @Test
  void coordinatorCanManageCareMembershipsBySyncAndCannotOrphanElderly() throws Exception {
    UUID ownerId = userIds.getFirst();
    var initialPull = post("/api/sync/pull", "{}");
    List<Map<String, Object>> memberships =
        JsonPath.read(initialPull.body(), "$.data.changes.care_memberships.created");
    Map<String, Object> ownerMembership =
        memberships.stream()
            .filter(
                m ->
                    elderly.toString().equals(m.get("elderly_id"))
                        && ownerId.toString().equals(m.get("user_id")))
            .findFirst()
            .orElseThrow();
    String ownerMembershipId = ownerMembership.get("id").toString();

    // 1. Sole coordinator cannot strip their own FAMILY_COORDINATOR role, revoke, or delete
    String orphanRoles =
        """
        {"id":"%s","elderly_id":"%s","user_id":"%s","roles":"[\\"CAREGIVER\\"]","status":"ACTIVE"}
        """
            .formatted(ownerMembershipId, elderly, ownerId);
    assertThat(push("care_memberships", "updated", orphanRoles, pullTimestamp()).statusCode())
        .isEqualTo(400);

    String orphanRevoke =
        """
        {"id":"%s","elderly_id":"%s","user_id":"%s","roles":"[\\"FAMILY_COORDINATOR\\"]","status":"REVOKED"}
        """
            .formatted(ownerMembershipId, elderly, ownerId);
    assertThat(push("care_memberships", "updated", orphanRevoke, pullTimestamp()).statusCode())
        .isEqualTo(400);

    String orphanDelete =
        "{\"lastPulledAt\":"
            + pullTimestamp()
            + ",\"changes\":{\"care_memberships\":{\"deleted\":[\""
            + ownerMembershipId
            + "\"]}}}";
    assertThat(post("/api/sync/push", orphanDelete).statusCode()).isEqualTo(400);

    // 2. Coordinator enables dual role (Coordinator + Caregiver) on themselves
    String selfDualRole =
        """
        {"id":"%s","elderly_id":"%s","user_id":"%s","roles":"[\\"CAREGIVER\\",\\"FAMILY_COORDINATOR\\"]","status":"ACTIVE"}
        """
            .formatted(ownerMembershipId, elderly, ownerId);
    assertThat(push("care_memberships", "updated", selfDualRole, pullTimestamp()).statusCode())
        .isEqualTo(200);

    // 3. Coordinator adds a caregiver via sync push, caregiver pulls, then coordinator revokes via
    // push
    User caregiver = user();
    caregiver.setRole(Role.CAREGIVER);
    users.save(caregiver);
    UUID caregiverMembershipId = UUID.randomUUID();
    String addCaregiver =
        """
        {"id":"%s","elderly_id":"%s","user_id":"%s","roles":"[\\"CAREGIVER\\"]","status":"ACTIVE"}
        """
            .formatted(caregiverMembershipId, elderly, caregiver.getId());
    assertThat(push("care_memberships", "created", addCaregiver, pullTimestamp()).statusCode())
        .isEqualTo(200);

    String coordinatorToken = token;
    token = jwt.generateToken(new UserPrincipal(caregiver));
    long caregiverCursor = pullTimestamp();

    token = coordinatorToken;
    String revokeCaregiver =
        """
        {"id":"%s","elderly_id":"%s","user_id":"%s","roles":"[\\"CAREGIVER\\"]","status":"REVOKED"}
        """
            .formatted(caregiverMembershipId, elderly, caregiver.getId());
    assertThat(push("care_memberships", "updated", revokeCaregiver, pullTimestamp()).statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(caregiver));
    var revokedPull = post("/api/sync/pull", "{\"lastPulledAt\":" + caregiverCursor + "}");
    assertThat(JsonPath.<List<String>>read(revokedPull.body(), "$.data.changes.elderlies.deleted"))
        .contains(elderly.toString());
    token = coordinatorToken;
  }

  private User user() {
    User user =
        users.save(
            User.builder()
                .firstName("Sync")
                .lastName("Test")
                .email(UUID.randomUUID() + "@sync.test")
                .passwordHash("no-login")
                .role(Role.FAMILY_COORDINATOR)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private UUID elderly(User owner) {
    Elderly saved =
        elderlies.save(
            Elderly.builder().firstName("Sync").lastName("Test").familyCoordinator(owner).build());
    elderlyIds.add(saved.getId());
    return saved.getId();
  }

  private Map<String, Object> row(UUID id) {
    return jdbc.queryForMap("SELECT * FROM routines WHERE id=:id", Map.of("id", id));
  }

  private String routine(UUID id, UUID elderlyId, String recurrence, String extra) {
    return "{\"id\":\""
        + id
        + "\",\"elderly_id\":\""
        + elderlyId
        + "\",\"title\":\"Rutina\",\"description\":null,\"recurrence\":\""
        + recurrence
        + "\",\"scheduled_time\":\"09:00\""
        + extra
        + "}";
  }

  private HttpResponse<String> push(String table, String operation, String records, long cursor)
      throws Exception {
    return post(
        "/api/sync/push",
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\""
            + table
            + "\":{\""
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
