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

/**
 * ELDERLY agenda coverage on the official {@code visits} contract (replaces the former care_visits
 * parallel tests).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SyncCareVisitsIntegrationTest {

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
  private UUID elderlyUserId;
  private UUID otherOwnerId;
  private String token;

  @BeforeEach
  void setUp() {
    User coordinator = user(Role.FAMILY_COORDINATOR);
    User caregiver = user(Role.CAREGIVER);
    User elderlyUser = user(Role.ELDERLY);
    User otherOwner = user(Role.FAMILY_COORDINATOR);
    coordinatorId = coordinator.getId();
    caregiverId = caregiver.getId();
    elderlyUserId = elderlyUser.getId();
    otherOwnerId = otherOwner.getId();
    elderly = elderly(coordinator);
    otherElderly = elderly(otherOwner);
    careMembershipService.upsertMembership(
        elderly, coordinatorId, MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));
    careMembershipService.upsertMembership(
        elderly, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderly, elderlyUserId, MembershipStatus.ACTIVE, Set.of(Role.ELDERLY));
    careMembershipService.upsertMembership(
        otherElderly, otherOwnerId, MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));
    token = jwt.generateToken(new UserPrincipal(coordinator));
  }

  @AfterEach
  void cleanUp() {
    var params = Map.of("ids", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM visits WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void coordinatorVisitAppearsInElderlyPullWithAgendaProjectionAndTombstone() throws Exception {
    UUID visitId = UUID.randomUUID();
    assertThat(
            push("created", visit(visitId, elderly, caregiverId, "EXTERNAL"), pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(elderlyUserId).orElseThrow()));
    var elderlyPull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> elderlyCreated =
        JsonPath.read(elderlyPull.body(), "$.data.changes.visits.created");
    assertThat(elderlyCreated)
        .filteredOn(r -> visitId.toString().equals(r.get("id")))
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.get("elderly_id")).isEqualTo(elderly.toString());
              assertThat(r.get("title")).isEqualTo("Revisión Cardiología");
              assertThat(r.get("professional")).isNull();
              assertThat(r.get("visit_date")).isEqualTo("2026-12-15");
              assertThat(r.get("start_time")).isEqualTo("10:00");
              assertThat(r).containsKeys("id", "created_at", "updated_at");
              assertThat(r).doesNotContainKey("end_time");
              assertThat(r).doesNotContainKey("modality");
              assertThat(r).doesNotContainKey("location");
              assertThat(r).doesNotContainKey("attendee_id");
              assertThat(r).doesNotContainKey("notes");
            });

    token = jwt.generateToken(new UserPrincipal(users.findById(coordinatorId).orElseThrow()));
    long cursor = pullTimestamp();
    String delete =
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"visits\":{\"deleted\":[\""
            + visitId
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(elderlyUserId).orElseThrow()));
    var afterDelete = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(JsonPath.<List<String>>read(afterDelete.body(), "$.data.changes.visits.deleted"))
        .contains(visitId.toString());
  }

  @Test
  void elderlyWriteRejectedAndOtherCircleIsolated() throws Exception {
    UUID visitId = UUID.randomUUID();
    token = jwt.generateToken(new UserPrincipal(users.findById(elderlyUserId).orElseThrow()));
    assertThat(
            push("created", visit(visitId, elderly, caregiverId, "HOME"), pullTimestamp())
                .statusCode())
        .isEqualTo(404);

    token = jwt.generateToken(new UserPrincipal(users.findById(coordinatorId).orElseThrow()));
    UUID ownVisit = UUID.randomUUID();
    UUID foreignVisit = UUID.randomUUID();
    assertThat(
            push("created", visit(ownVisit, elderly, caregiverId, "HOME"), pullTimestamp())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            push(
                    "created",
                    visit(foreignVisit, otherElderly, otherOwnerId, "HOME"),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(404);

    token = jwt.generateToken(new UserPrincipal(users.findById(otherOwnerId).orElseThrow()));
    assertThat(
            push(
                    "created",
                    visit(foreignVisit, otherElderly, otherOwnerId, "HOME"),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(elderlyUserId).orElseThrow()));
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> created = JsonPath.read(pull.body(), "$.data.changes.visits.created");
    assertThat(created).anySatisfy(r -> assertThat(r.get("id")).isEqualTo(ownVisit.toString()));
    assertThat(created).noneMatch(r -> foreignVisit.toString().equals(r.get("id")));
  }

  private User user(Role role) {
    User user =
        users.save(
            User.builder()
                .firstName("Visit")
                .lastName("Elderly")
                .email(UUID.randomUUID() + "@visit.elderly.test")
                .passwordHash("no-login")
                .role(role)
                .onboardingComplete(true)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private UUID elderly(User owner) {
    Elderly saved =
        elderlies.save(
            Elderly.builder()
                .firstName("Visit")
                .lastName("Elderly")
                .familyCoordinator(owner)
                .build());
    elderlyIds.add(saved.getId());
    return saved.getId();
  }

  private String visit(UUID id, UUID elderlyId, UUID attendee, String modality) {
    return "{\"id\":\""
        + id
        + "\",\"elderly_id\":\""
        + elderlyId
        + "\",\"title\":\"Revisión Cardiología\",\"professional\":null,\"modality\":\""
        + modality
        + "\",\"visit_date\":\"2026-12-15\",\"start_time\":\"10:00\",\"end_time\":\"11:30\","
        + "\"location\":\"Hospital Clínico, Planta 2\",\"attendee_id\":\""
        + attendee
        + "\",\"notes\":\"Llevar registro de tensiones\"}";
  }

  private HttpResponse<String> push(String operation, String records, long cursor)
      throws Exception {
    return post(
        "/api/sync/push",
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"visits\":{\""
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
