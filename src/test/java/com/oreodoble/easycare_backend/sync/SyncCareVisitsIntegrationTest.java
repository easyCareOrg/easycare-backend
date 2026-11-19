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
        elderly, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderly, elderlyUserId, MembershipStatus.ACTIVE, Set.of(Role.ELDERLY));
    token = jwt.generateToken(new UserPrincipal(coordinator));
  }

  @AfterEach
  void cleanUp() {
    var params = Map.of("ids", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM care_visits WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void coordinatorCreatesEditsDeletesAndAuthorizedUsersPull() throws Exception {
    UUID visitId = UUID.randomUUID();
    assertThat(push("created", visit(visitId, elderly, homeExtras()), pullTimestamp()).statusCode())
        .isEqualTo(200);

    Map<String, Object> row =
        jdbc.queryForMap("SELECT * FROM care_visits WHERE id=:id", Map.of("id", visitId));
    assertThat(row.get("title")).isEqualTo("Revision cardiologia");
    assertThat(row.get("location").toString()).isEqualTo("Domicilio habitual");

    assertThat(
            push(
                    "updated",
                    visit(
                        visitId,
                        elderly,
                        ",\"visit_date\":\"2026-12-01\",\"start_time\":\"10:00\",\"end_time\":\"11:00\","
                            + "\"title\":\"Revision actualizada\",\"professional_name\":\"Dra. Perez\","
                            + "\"specialty\":\"Cardiologia\",\"modality\":\"EXTERNAL\","
                            + "\"location\":\"Hospital General\",\"companion_type\":\"FAMILY\","
                            + "\"preparation_notes\":\"Ayunas\""),
                    pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    var caregiverPull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> caregiverCreated =
        JsonPath.read(caregiverPull.body(), "$.data.changes.care_visits.created");
    assertThat(caregiverCreated)
        .anySatisfy(
            r -> {
              assertThat(r.get("id")).isEqualTo(visitId.toString());
              assertThat(r.get("end_time")).isEqualTo("11:00");
              assertThat(r.get("modality")).isEqualTo("EXTERNAL");
              assertThat(r.get("preparation_notes")).isEqualTo("Ayunas");
            });

    token = jwt.generateToken(new UserPrincipal(users.findById(elderlyUserId).orElseThrow()));
    var elderlyPull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> elderlyCreated =
        JsonPath.read(elderlyPull.body(), "$.data.changes.care_visits.created");
    assertThat(elderlyCreated)
        .filteredOn(r -> visitId.toString().equals(r.get("id")))
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.get("title")).isEqualTo("Revision actualizada");
              assertThat(r.get("start_time")).isEqualTo("10:00");
              assertThat(r.get("professional_name")).isEqualTo("Dra. Perez");
              assertThat(r.get("specialty")).isEqualTo("Cardiologia");
              assertThat(r).doesNotContainKey("end_time");
              assertThat(r).doesNotContainKey("modality");
              assertThat(r).doesNotContainKey("location");
              assertThat(r).doesNotContainKey("companion_type");
              assertThat(r).doesNotContainKey("preparation_notes");
            });

    token = jwt.generateToken(new UserPrincipal(users.findById(coordinatorId).orElseThrow()));
    long cursor = pullTimestamp();
    String delete =
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"care_visits\":{\"deleted\":[\""
            + visitId
            + "\"]}}}";
    assertThat(post("/api/sync/push", delete).statusCode()).isEqualTo(200);
    var afterDelete = post("/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(
            JsonPath.<List<String>>read(afterDelete.body(), "$.data.changes.care_visits.deleted"))
        .contains(visitId.toString());
  }

  @Test
  void caregiverAndElderlyWritesRejectedAndCircleIsolation() throws Exception {
    UUID visitId = UUID.randomUUID();
    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    assertThat(push("created", visit(visitId, elderly, homeExtras()), pullTimestamp()).statusCode())
        .isEqualTo(404);

    token = jwt.generateToken(new UserPrincipal(users.findById(elderlyUserId).orElseThrow()));
    assertThat(push("created", visit(visitId, elderly, homeExtras()), pullTimestamp()).statusCode())
        .isEqualTo(404);

    token = jwt.generateToken(new UserPrincipal(users.findById(coordinatorId).orElseThrow()));
    UUID ownVisit = UUID.randomUUID();
    UUID foreignVisit = UUID.randomUUID();
    assertThat(
            push("created", visit(ownVisit, elderly, homeExtras()), pullTimestamp()).statusCode())
        .isEqualTo(200);
    assertThat(
            push("created", visit(foreignVisit, otherElderly, homeExtras()), pullTimestamp())
                .statusCode())
        .isEqualTo(404);

    token = jwt.generateToken(new UserPrincipal(users.findById(otherOwnerId).orElseThrow()));
    assertThat(
            push("created", visit(foreignVisit, otherElderly, homeExtras()), pullTimestamp())
                .statusCode())
        .isEqualTo(200);

    token = jwt.generateToken(new UserPrincipal(users.findById(caregiverId).orElseThrow()));
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> created =
        JsonPath.read(pull.body(), "$.data.changes.care_visits.created");
    assertThat(created).anySatisfy(r -> assertThat(r.get("id")).isEqualTo(ownVisit.toString()));
    assertThat(created).noneMatch(r -> foreignVisit.toString().equals(r.get("id")));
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
                .onboardingComplete(true)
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

  private static String homeExtras() {
    return ",\"visit_date\":\"2026-11-25\",\"start_time\":\"09:00\",\"end_time\":\"10:00\","
        + "\"title\":\"Revision cardiologia\",\"professional_name\":null,\"specialty\":null,"
        + "\"modality\":\"HOME\",\"location\":\"Domicilio habitual\","
        + "\"companion_type\":\"ON_DUTY_CAREGIVER\",\"preparation_notes\":null";
  }

  private String visit(UUID id, UUID elderlyId, String extras) {
    return "{\"id\":\"" + id + "\",\"elderly_id\":\"" + elderlyId + "\"" + extras + "}";
  }

  private HttpResponse<String> push(String operation, String records, long cursor)
      throws Exception {
    return post(
        "/api/sync/push",
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"care_visits\":{\""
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
