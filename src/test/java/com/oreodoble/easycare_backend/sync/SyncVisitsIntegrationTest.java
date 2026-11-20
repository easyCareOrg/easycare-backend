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
class SyncVisitsIntegrationTest {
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
  private UUID coordinatorId;
  private UUID caregiverId;
  private UUID outsiderId;
  private String token;

  @BeforeEach
  void setUp() {
    User coordinator = user(Role.FAMILY_COORDINATOR);
    User caregiver = user(Role.CAREGIVER);
    User outsider = user(Role.CAREGIVER);
    coordinatorId = coordinator.getId();
    caregiverId = caregiver.getId();
    outsiderId = outsider.getId();
    elderly = elderly(coordinator);
    careMembershipService.upsertMembership(
        elderly, coordinatorId, MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));
    careMembershipService.upsertMembership(
        elderly, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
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
  void coordinatorCreatesExternalVisitAndCaregiverPullsIt() throws Exception {
    UUID visitId = UUID.randomUUID();
    assertThat(
            push("created", visit(visitId, "EXTERNAL", caregiverId), pullTimestamp()).statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> created = JsonPath.read(pull.body(), "$.data.changes.visits.created");
    assertThat(created)
        .filteredOn(r -> visitId.toString().equals(r.get("id")))
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.get("title")).isEqualTo("Revisión Cardiología");
              assertThat(r.get("modality")).isEqualTo("EXTERNAL");
              assertThat(r.get("visit_date")).isEqualTo("2026-12-15");
              assertThat(r.get("start_time")).isEqualTo("10:00");
              assertThat(r.get("end_time")).isEqualTo("11:30");
              assertThat(r.get("location")).isEqualTo("Hospital Clínico, Planta 2");
              assertThat(r.get("attendee_id")).isEqualTo(caregiverId.toString());
              assertThat(r.get("notes")).isEqualTo("Llevar registro de tensiones");
              assertThat(r.get("professional")).isNull();
            });
  }

  @Test
  void homeVisitStoresFixedAddress() throws Exception {
    UUID visitId = UUID.randomUUID();
    assertThat(push("created", visit(visitId, "HOME", coordinatorId), pullTimestamp()).statusCode())
        .isEqualTo(200);
    assertThat(row(visitId).get("location")).isEqualTo("Domicilio habitual");
  }

  @Test
  void caregiverCannotWriteVisits() throws Exception {
    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    var response =
        push("created", visit(UUID.randomUUID(), "EXTERNAL", caregiverId), pullTimestamp());
    assertThat(response.statusCode()).isEqualTo(404);
  }

  @Test
  void attendeeMustBeActiveCircleMember() throws Exception {
    var response =
        push("created", visit(UUID.randomUUID(), "EXTERNAL", outsiderId), pullTimestamp());
    assertThat(response.statusCode()).isEqualTo(400);
  }

  @Test
  void coordinatorEditsAndDeletesVisit() throws Exception {
    UUID visitId = UUID.randomUUID();
    assertThat(
            push("created", visit(visitId, "EXTERNAL", caregiverId), pullTimestamp()).statusCode())
        .isEqualTo(200);
    assertThat(push("updated", visit(visitId, "HOME", coordinatorId), pullTimestamp()).statusCode())
        .isEqualTo(200);
    assertThat(row(visitId).get("modality")).isEqualTo("HOME");
    assertThat(row(visitId).get("attendee_id").toString()).isEqualTo(coordinatorId.toString());

    String delete =
        "{\"lastPulledAt\":"
            + pullTimestamp()
            + ",\"changes\":{\"visits\":{\"deleted\":[\""
            + visitId
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);
    assertThat(row(visitId).get("deleted_at")).isNotNull();
  }

  @Test
  void editingKeepsNoInactiveAttendeeButDeleteStillWorks() throws Exception {
    UUID visitId = UUID.randomUUID();
    assertThat(
            push("created", visit(visitId, "EXTERNAL", caregiverId), pullTimestamp()).statusCode())
        .isEqualTo(200);

    careMembershipService.upsertMembership(
        elderly, caregiverId, MembershipStatus.INACTIVE, Set.of(Role.CAREGIVER));

    // Only the title changes: the attendee is re-checked anyway.
    String titleOnly =
        visit(visitId, "EXTERNAL", caregiverId).replace("Revisión Cardiología", "Analítica");
    assertThat(push("updated", titleOnly, pullTimestamp()).statusCode()).isEqualTo(400);
    assertThat(row(visitId).get("title")).isEqualTo("Revisión Cardiología");

    // Choosing an active attendee fixes it.
    assertThat(
            push("updated", visit(visitId, "EXTERNAL", coordinatorId), pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    // A visit whose attendee is no longer active can always be deleted.
    UUID orphanId = UUID.randomUUID();
    careMembershipService.upsertMembership(
        elderly, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    assertThat(
            push("created", visit(orphanId, "EXTERNAL", caregiverId), pullTimestamp()).statusCode())
        .isEqualTo(200);
    careMembershipService.upsertMembership(
        elderly, caregiverId, MembershipStatus.INACTIVE, Set.of(Role.CAREGIVER));
    String delete =
        "{\"lastPulledAt\":"
            + pullTimestamp()
            + ",\"changes\":{\"visits\":{\"deleted\":[\""
            + orphanId
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);
    assertThat(row(orphanId).get("deleted_at")).isNotNull();
  }

  @Test
  void revokingAttendeeInSameBatchRejectsTheVisitUpdate() throws Exception {
    UUID visitId = UUID.randomUUID();
    assertThat(
            push("created", visit(visitId, "EXTERNAL", caregiverId), pullTimestamp()).statusCode())
        .isEqualTo(200);
    UUID membershipId =
        jdbc.queryForObject(
            "SELECT id FROM care_memberships WHERE elderly_id=:elderly AND user_id=:user",
            Map.of("elderly", elderly, "user", caregiverId),
            UUID.class);
    String titleOnly =
        visit(visitId, "EXTERNAL", caregiverId).replace("Revisión Cardiología", "Analítica");
    String body =
        """
        {"lastPulledAt":%d,"changes":{
          "care_memberships":{"updated":[{"id":"%s","elderly_id":"%s","user_id":"%s",
            "roles":"[\\"CAREGIVER\\"]","status":"REVOKED"}]},
          "visits":{"updated":[%s]}
        }}
        """
            .formatted(pullTimestamp(), membershipId, elderly, caregiverId, titleOnly);
    assertThat(post("/api/sync/push", body).statusCode()).isEqualTo(400);
    // The whole batch is rejected: neither the revocation nor the edit is applied.
    assertThat(row(visitId).get("title")).isEqualTo("Revisión Cardiología");
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM care_memberships WHERE id=:id",
                Map.of("id", membershipId),
                String.class))
        .isEqualTo("ACTIVE");
  }

  private User user(Role role) {
    User user =
        users.save(
            User.builder()
                .firstName("Visit")
                .lastName("Test")
                .email(UUID.randomUUID() + "@visit.test")
                .passwordHash("no-login")
                .role(role)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private UUID elderly(User owner) {
    Elderly saved =
        elderlies.save(
            Elderly.builder().firstName("Visit").lastName("Test").familyCoordinator(owner).build());
    elderlyIds.add(saved.getId());
    return saved.getId();
  }

  private Map<String, Object> row(UUID id) {
    return jdbc.queryForMap("SELECT * FROM visits WHERE id=:id", Map.of("id", id));
  }

  private String visit(UUID id, String modality, UUID attendee) {
    return "{\"id\":\""
        + id
        + "\",\"elderly_id\":\""
        + elderly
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
