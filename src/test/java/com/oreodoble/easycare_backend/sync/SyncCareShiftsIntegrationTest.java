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
class SyncCareShiftsIntegrationTest {
  @Value("${local.server.port}")
  private int port;

  @Autowired private UserRepository users;
  @Autowired private ElderlyRepository elderlies;
  @Autowired private JwtService jwt;
  @Autowired private CareMembershipService careMembershipService;
  @Autowired private NamedParameterJdbcTemplate jdbc;

  private final List<UUID> userIds = new ArrayList<>();
  private final List<UUID> elderlyIds = new ArrayList<>();
  private UUID elderly;
  private UUID otherElderly;
  private UUID coordinatorId;
  private UUID caregiverId;
  private UUID peerCaregiverId;
  private UUID otherOwnerId;
  private String token;

  @BeforeEach
  void setUp() {
    User coordinator = user(Role.FAMILY_COORDINATOR);
    User caregiver = user(Role.CAREGIVER);
    User peer = user(Role.CAREGIVER);
    User otherOwner = user(Role.FAMILY_COORDINATOR);
    coordinatorId = coordinator.getId();
    caregiverId = caregiver.getId();
    peerCaregiverId = peer.getId();
    otherOwnerId = otherOwner.getId();
    elderly = elderly(coordinator);
    otherElderly = elderly(otherOwner);
    careMembershipService.upsertMembership(
        elderly, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderly, peerCaregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    token = jwt.generateToken(new UserPrincipal(coordinator));
  }

  @AfterEach
  void cleanUp() {
    var params = Map.of("ids", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM care_shifts WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void coordinatorCreatesAndCaregiverPullsAllCircleShifts() throws Exception {
    UUID ownShift = UUID.randomUUID();
    UUID peerShift = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(ownShift, elderly, caregiverId, "ONCE", extrasOnce())
                        + ","
                        + shift(peerShift, elderly, peerCaregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> created =
        JsonPath.read(pull.body(), "$.data.changes.care_shifts.created");
    assertThat(created)
        .anySatisfy(r -> assertThat(r.get("id")).isEqualTo(ownShift.toString()))
        .anySatisfy(r -> assertThat(r.get("id")).isEqualTo(peerShift.toString()));
    assertThat(created)
        .filteredOn(r -> ownShift.toString().equals(r.get("id")))
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.get("start_date")).isEqualTo("2026-11-20");
              assertThat(r.get("start_time")).isEqualTo("08:00");
              assertThat(r.get("end_time")).isEqualTo("16:00");
              assertThat(r.get("assignment_type")).isEqualTo("ONCE");
              assertThat(r.get("week_days")).isNull();
              assertThat(r.get("end_date")).isNull();
            });
  }

  @Test
  void editReassignDeleteAndInactiveAssigneeRules() throws Exception {
    UUID shiftId = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(shiftId, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    assertThat(
            push(
                    "care_shifts",
                    "updated",
                    shift(
                        shiftId,
                        elderly,
                        peerCaregiverId,
                        "ONCE",
                        extrasOnce() + ",\"notes\":\"Reasignado\""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    assertThat(row(shiftId).get("caregiver_id").toString()).isEqualTo(peerCaregiverId.toString());
    assertThat(row(shiftId).get("notes")).isEqualTo("Reasignado");

    careMembershipService.upsertMembership(
        elderly, peerCaregiverId, MembershipStatus.INACTIVE, Set.of(Role.CAREGIVER));
    assertThat(
            push(
                    "care_shifts",
                    "updated",
                    shift(
                        shiftId,
                        elderly,
                        peerCaregiverId,
                        "ONCE",
                        extrasOnce() + ",\"notes\":\"Histórico\""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    assertThat(row(shiftId).get("notes")).isEqualTo("Histórico");

    // Reassign to an active caregiver remains allowed; reassign to inactive is rejected.
    assertThat(
            push(
                    "care_shifts",
                    "updated",
                    shift(shiftId, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            push(
                    "care_shifts",
                    "updated",
                    shift(shiftId, elderly, peerCaregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);

    long cursor = pullTimestamp();
    String delete =
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"care_shifts\":{\"deleted\":[\""
            + shiftId
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);
    assertThat(
            jdbc.queryForObject(
                "SELECT deleted_at IS NOT NULL FROM care_shifts WHERE id=:id",
                Map.of("id", shiftId),
                Boolean.class))
        .isTrue();
  }

  @Test
  void rolesForeignCircleAndInactiveCreateAreRejected() throws Exception {
    UUID shiftId = UUID.randomUUID();
    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(shiftId, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(404);

    token = jwt.generateToken(new UserPrincipal(users.findById(coordinatorId).orElseThrow()));
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(UUID.randomUUID(), otherElderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(404);

    User inactive = user(Role.CAREGIVER);
    careMembershipService.upsertMembership(
        elderly, inactive.getId(), MembershipStatus.INACTIVE, Set.of(Role.CAREGIVER));
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(UUID.randomUUID(), elderly, inactive.getId(), "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);
  }

  @Test
  void batchWithRevokedDestinationIsAtomicAndConflictSurfaces409() throws Exception {
    UUID membershipId =
        jdbc.queryForObject(
            "SELECT id FROM care_memberships WHERE elderly_id=:elderly AND user_id=:user",
            Map.of("elderly", elderly, "user", caregiverId),
            UUID.class);
    UUID shiftId = UUID.randomUUID();
    long cursor = pullTimestamp();
    String body =
        """
        {"lastPulledAt":%d,"changes":{
          "care_memberships":{"updated":[{"id":"%s","elderly_id":"%s","user_id":"%s",
            "roles":"[\\"CAREGIVER\\"]","status":"REVOKED"}]},
          "care_shifts":{"created":[%s]}
        }}
        """
            .formatted(
                cursor,
                membershipId,
                elderly,
                caregiverId,
                shift(shiftId, elderly, caregiverId, "ONCE", extrasOnce()));
    assertThat(post("/api/sync/push", body).statusCode()).isEqualTo(400);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM care_shifts WHERE id=:id",
                Map.of("id", shiftId),
                Integer.class))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM care_memberships WHERE id=:id",
                Map.of("id", membershipId),
                String.class))
        .isEqualTo("ACTIVE");

    UUID first = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(first, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    long conflictCursor = pullTimestamp();
    jdbc.update(
        "UPDATE care_shifts SET notes='Servidor',updated_at=(CURRENT_TIMESTAMP + interval '2 milliseconds') WHERE id=:id",
        Map.of("id", first));
    UUID second = UUID.randomUUID();
    var response =
        push(
            "care_shifts",
            "updated",
            shift(first, elderly, caregiverId, "ONCE", extrasOnce() + ",\"notes\":\"Cliente\"")
                + ","
                + shift(second, elderly, peerCaregiverId, "ONCE", extrasOnce()),
            conflictCursor);
    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM care_shifts WHERE id=:id",
                Map.of("id", second),
                Integer.class))
        .isZero();
    assertThat(row(first).get("notes")).isEqualTo("Servidor");
  }

  @Test
  void invalidTypesAndOpenWeeklyOvernightAreHandled() throws Exception {
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(UUID.randomUUID(), elderly, caregiverId, "DAILY", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(
                        UUID.randomUUID(),
                        elderly,
                        caregiverId,
                        "ONCE",
                        ",\"start_date\":\"2026-11-20\",\"end_date\":null,\"week_days\":null,"
                            + "\"start_time\":\"10:00\",\"end_time\":\"10:00\",\"notes\":null"),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(
                        UUID.randomUUID(),
                        elderly,
                        caregiverId,
                        "WEEKLY",
                        ",\"start_date\":\"2026-11-01\",\"end_date\":null,\"week_days\":\"1,8\","
                            + "\"start_time\":\"22:00\",\"end_time\":\"06:00\",\"notes\":null"),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);

    UUID openWeekly = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(
                        openWeekly,
                        elderly,
                        caregiverId,
                        "WEEKLY",
                        ",\"start_date\":\"2026-11-01\",\"end_date\":null,\"week_days\":\"1,3,5\","
                            + "\"start_time\":\"22:00\",\"end_time\":\"06:00\",\"notes\":\"Noche\""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    Map<String, Object> stored = row(openWeekly);
    assertThat(stored.get("assignment_type")).isEqualTo("WEEKLY");
    assertThat(stored.get("end_date")).isNull();
    assertThat(stored.get("week_days")).isEqualTo("1,3,5");
    assertThat(stored.get("start_time").toString()).startsWith("22:00");
    assertThat(stored.get("end_time").toString()).startsWith("06:00");
  }

  @Test
  void initialPullIncludesCareShiftsAndSnapshotRecoversStaleRows() throws Exception {
    UUID ancient = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(ancient, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    var initial = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    assertThat(JsonPath.<Map<String, Object>>read(initial.body(), "$.data.changes"))
        .containsKey("care_shifts");
    assertThat(
            JsonPath.<List<Map<String, Object>>>read(
                initial.body(), "$.data.changes.care_shifts.created"))
        .anySatisfy(r -> assertThat(r.get("id")).isEqualTo(ancient.toString()));

    long cursor = ((Number) JsonPath.read(initial.body(), "$.data.timestamp")).longValue();
    jdbc.update(
        "UPDATE care_shifts SET updated_at = (CURRENT_TIMESTAMP - interval '1 day') WHERE id=:id",
        Map.of("id", ancient));

    var incremental = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    List<Map<String, Object>> incrementalCreated =
        JsonPath.read(incremental.body(), "$.data.changes.care_shifts.created");
    List<Map<String, Object>> incrementalUpdated =
        JsonPath.read(incremental.body(), "$.data.changes.care_shifts.updated");
    assertThat(incrementalCreated).noneMatch(r -> ancient.toString().equals(r.get("id")));
    assertThat(incrementalUpdated).noneMatch(r -> ancient.toString().equals(r.get("id")));

    var snapshot = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    assertThat(
            JsonPath.<List<Map<String, Object>>>read(
                snapshot.body(), "$.data.changes.care_shifts.created"))
        .anySatisfy(r -> assertThat(r.get("id")).isEqualTo(ancient.toString()));
  }

  @Test
  void revokedMembershipTombsCareShiftsForFormerMember() throws Exception {
    UUID shiftId = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(shiftId, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    var initial = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    long cursor = ((Number) JsonPath.read(initial.body(), "$.data.timestamp")).longValue();

    jdbc.update(
        "UPDATE care_memberships SET status = 'REVOKED', updated_at = (CURRENT_TIMESTAMP + interval '5 milliseconds') WHERE elderly_id = :elderly AND user_id = :user",
        Map.of("elderly", elderly, "user", caregiverId));

    var revoked = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(JsonPath.<List<String>>read(revoked.body(), "$.data.changes.care_shifts.deleted"))
        .contains(shiftId.toString());
  }

  @Test
  void incrementalSoftDeleteEmitsTombstonesWithoutResurrectingRows() throws Exception {
    UUID shiftId = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(shiftId, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    var initial = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    long cursor = ((Number) JsonPath.read(initial.body(), "$.data.timestamp")).longValue();
    assertThat(
            JsonPath.<List<Map<String, Object>>>read(
                initial.body(), "$.data.changes.care_shifts.created"))
        .anySatisfy(r -> assertThat(r.get("id")).isEqualTo(shiftId.toString()));

    String delete =
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"care_shifts\":{\"deleted\":[\""
            + shiftId
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);

    var afterDelete = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(
            JsonPath.<List<String>>read(afterDelete.body(), "$.data.changes.care_shifts.deleted"))
        .contains(shiftId.toString());
    assertThat(
            JsonPath.<List<Map<String, Object>>>read(
                afterDelete.body(), "$.data.changes.care_shifts.created"))
        .noneMatch(r -> shiftId.toString().equals(r.get("id")));
    assertThat(
            JsonPath.<List<Map<String, Object>>>read(
                afterDelete.body(), "$.data.changes.care_shifts.updated"))
        .noneMatch(r -> shiftId.toString().equals(r.get("id")));
  }

  @Test
  void incrementalRevocationTombsWithoutReintroducingRevokedCircle() throws Exception {
    UUID keptShift = UUID.randomUUID();
    UUID revokedCircleShift = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(keptShift, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    User dualCaregiver = user(Role.CAREGIVER);
    UUID secondCircle = elderly(users.findById(coordinatorId).orElseThrow());
    careMembershipService.upsertMembership(
        secondCircle, dualCaregiver.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderly, dualCaregiver.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));

    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(
                        revokedCircleShift,
                        secondCircle,
                        dualCaregiver.getId(),
                        "ONCE",
                        extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(dualCaregiver));
    var initial = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    long cursor = ((Number) JsonPath.read(initial.body(), "$.data.timestamp")).longValue();

    jdbc.update(
        "UPDATE care_memberships SET status = 'REVOKED', updated_at = (CURRENT_TIMESTAMP + interval '5 milliseconds') WHERE elderly_id = :elderly AND user_id = :user",
        Map.of("elderly", secondCircle, "user", dualCaregiver.getId()));
    jdbc.update(
        "UPDATE care_shifts SET updated_at = (CURRENT_TIMESTAMP - interval '1 day') WHERE id IN (:a, :b)",
        Map.of("a", keptShift, "b", revokedCircleShift));

    var incremental = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    List<Map<String, Object>> created =
        JsonPath.read(incremental.body(), "$.data.changes.care_shifts.created");
    List<Map<String, Object>> updated =
        JsonPath.read(incremental.body(), "$.data.changes.care_shifts.updated");
    assertThat(created).noneMatch(r -> revokedCircleShift.toString().equals(r.get("id")));
    assertThat(updated).noneMatch(r -> revokedCircleShift.toString().equals(r.get("id")));
    assertThat(created).noneMatch(r -> keptShift.toString().equals(r.get("id")));
    assertThat(updated).noneMatch(r -> keptShift.toString().equals(r.get("id")));
    assertThat(
            JsonPath.<List<String>>read(incremental.body(), "$.data.changes.care_shifts.deleted"))
        .contains(revokedCircleShift.toString())
        .doesNotContain(keptShift.toString());
  }

  @Test
  void caregiverCannotUpdateOrDeleteExistingShift() throws Exception {
    UUID shiftId = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(shiftId, elderly, caregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    assertThat(
            push(
                    "care_shifts",
                    "updated",
                    shift(
                        shiftId,
                        elderly,
                        caregiverId,
                        "ONCE",
                        extrasOnce() + ",\"notes\":\"No autorizado\""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(404);

    String delete =
        "{\"lastPulledAt\":"
            + pullTimestamp()
            + ",\"changes\":{\"care_shifts\":{\"deleted\":[\""
            + shiftId
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(404);
    assertThat(row(shiftId).get("deleted_at")).isNull();
  }

  @Test
  void destinationActiveOutsideCircleOrWithoutCaregiverRoleRejected() throws Exception {
    User foreignCaregiver = user(Role.CAREGIVER);
    careMembershipService.upsertMembership(
        otherElderly, foreignCaregiver.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(
                        UUID.randomUUID(), elderly, foreignCaregiver.getId(), "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);

    User coordinatorOnly = user(Role.FAMILY_COORDINATOR);
    careMembershipService.upsertMembership(
        elderly, coordinatorOnly.getId(), MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(
                        UUID.randomUUID(), elderly, coordinatorOnly.getId(), "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);
  }

  @Test
  void pullScopesCircleWithoutAuthorFilterAndRejectsElderlyTransferPlusDeleteConflict()
      throws Exception {
    UUID peerShift = UUID.randomUUID();
    UUID foreignShift = UUID.randomUUID();
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(peerShift, elderly, peerCaregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    String coordinatorToken = token;
    token = jwt.generateToken(new UserPrincipal(users.findById(otherOwnerId).orElseThrow()));
    User otherCaregiver = user(Role.CAREGIVER);
    careMembershipService.upsertMembership(
        otherElderly, otherCaregiver.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    assertThat(
            push(
                    "care_shifts",
                    "created",
                    shift(foreignShift, otherElderly, otherCaregiver.getId(), "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> created =
        JsonPath.read(pull.body(), "$.data.changes.care_shifts.created");
    assertThat(created).anySatisfy(r -> assertThat(r.get("id")).isEqualTo(peerShift.toString()));
    assertThat(created).noneMatch(r -> foreignShift.toString().equals(r.get("id")));

    token = coordinatorToken;
    assertThat(
            push(
                    "care_shifts",
                    "updated",
                    shift(peerShift, otherElderly, peerCaregiverId, "ONCE", extrasOnce()),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(400);

    long cursor = pullTimestamp();
    String delete =
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"care_shifts\":{\"deleted\":[\""
            + peerShift
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);
    var afterDelete = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(
            JsonPath.<List<String>>read(afterDelete.body(), "$.data.changes.care_shifts.deleted"))
        .contains(peerShift.toString());

    var resurrection =
        push(
            "care_shifts",
            "updated",
            shift(peerShift, elderly, peerCaregiverId, "ONCE", extrasOnce()),
            pullTimestamp());
    assertThat(resurrection.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<Boolean>read(resurrection.body(), "$.data.conflicts[0].deleted")).isTrue();
  }

  private User user(Role role) {
    User user =
        users.save(
            User.builder()
                .firstName("Shift")
                .lastName("Test")
                .email(UUID.randomUUID() + "@shift.test")
                .passwordHash("no-login")
                .role(role)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private UUID elderly(User owner) {
    Elderly saved =
        elderlies.save(
            Elderly.builder().firstName("Shift").lastName("Test").familyCoordinator(owner).build());
    elderlyIds.add(saved.getId());
    return saved.getId();
  }

  private Map<String, Object> row(UUID id) {
    return jdbc.queryForMap("SELECT * FROM care_shifts WHERE id=:id", Map.of("id", id));
  }

  private static String extrasOnce() {
    return ",\"start_date\":\"2026-11-20\",\"end_date\":null,\"week_days\":null,"
        + "\"start_time\":\"08:00\",\"end_time\":\"16:00\",\"notes\":null";
  }

  private String shift(
      UUID id, UUID elderlyId, UUID caregiver, String assignmentType, String extras) {
    return "{\"id\":\""
        + id
        + "\",\"elderly_id\":\""
        + elderlyId
        + "\",\"caregiver_id\":\""
        + caregiver
        + "\",\"assignment_type\":\""
        + assignmentType
        + "\""
        + extras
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
