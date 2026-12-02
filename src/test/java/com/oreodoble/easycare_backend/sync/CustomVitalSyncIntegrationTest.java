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
class CustomVitalSyncIntegrationTest {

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
  private User coordinator;
  private User caregiver1;
  private User caregiver2;
  private User elderlyUser;
  private String coordinatorToken;
  private String caregiver1Token;
  private String caregiver2Token;
  private String elderlyToken;

  @BeforeEach
  void setUp() {
    coordinator = createUser(Role.FAMILY_COORDINATOR);
    caregiver1 = createUser(Role.CAREGIVER);
    caregiver2 = createUser(Role.CAREGIVER);
    elderlyUser = createUser(Role.ELDERLY);

    elderlyA = createElderly(coordinator);
    elderlyB = createElderly(coordinator);

    careMembershipService.upsertMembership(
        elderlyA, caregiver1.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderlyA, caregiver2.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderlyA, elderlyUser.getId(), MembershipStatus.ACTIVE, Set.of(Role.ELDERLY));
    careMembershipService.upsertMembership(
        elderlyB, caregiver1.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));

    coordinatorToken = jwt.generateToken(new UserPrincipal(coordinator));
    caregiver1Token = jwt.generateToken(new UserPrincipal(caregiver1));
    caregiver2Token = jwt.generateToken(new UserPrincipal(caregiver2));
    elderlyToken = jwt.generateToken(new UserPrincipal(elderlyUser));
  }

  @AfterEach
  void cleanUp() {
    var params = Map.of("ids", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM care_alerts WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM vital_signs WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM custom_vital_types WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void caregiverCanCreateCustomVitalAndReadingInSameBatchAndOthersPullWithoutAlerts()
      throws Exception {
    UUID customTypeId = UUID.randomUUID();
    UUID vitalId = UUID.randomUUID();
    long cursor = pullTimestamp(caregiver1Token);

    String body =
        """
        {
          "lastPulledAt": %d,
          "changes": {
            "custom_vital_types": {
              "created": [{
                "id": "%s",
                "elderly_id": "%s",
                "caregiver_id": "%s",
                "name": "Diuresis",
                "unit": "ml"
              }]
            },
            "vital_signs": {
              "created": [{
                "id": "%s",
                "elderly_id": "%s",
                "caregiver_id": "%s",
                "type": "CUSTOM",
                "value_primary": 350,
                "value_secondary": null,
                "unit": "ml",
                "measured_at": 1700000000000,
                "custom_vital_type_id": "%s",
                "custom_name": "Diuresis"
              }]
            }
          }
        }
        """
            .formatted(
                cursor,
                customTypeId,
                elderlyA,
                caregiver1.getId(),
                vitalId,
                elderlyA,
                caregiver1.getId(),
                customTypeId);

    assertThat(post("/api/sync/push", caregiver1Token, body).statusCode()).isEqualTo(200);

    // Other caregiver and family coordinator both pull the custom type and reading.
    for (String readerToken : List.of(caregiver2Token, coordinatorToken)) {
      var pull = post("/api/sync/pull", readerToken, "{}");
      assertThat(pull.statusCode()).isEqualTo(200);
      List<Map<String, Object>> types =
          JsonPath.read(pull.body(), "$.data.changes.custom_vital_types.created");
      assertThat(types)
          .anySatisfy(
              row -> {
                assertThat(row.get("id")).isEqualTo(customTypeId.toString());
                assertThat(row.get("name")).isEqualTo("Diuresis");
                assertThat(row.get("unit")).isEqualTo("ml");
              });
      List<Map<String, Object>> vitals =
          JsonPath.read(pull.body(), "$.data.changes.vital_signs.created");
      assertThat(vitals)
          .anySatisfy(
              row -> {
                assertThat(row.get("id")).isEqualTo(vitalId.toString());
                assertThat(row.get("type")).isEqualTo("CUSTOM");
                assertThat(row.get("custom_vital_type_id")).isEqualTo(customTypeId.toString());
                assertThat(row.get("custom_name")).isEqualTo("Diuresis");
              });
    }

    // Elderly profile must never receive logbook custom vitals or readings.
    var elderlyPull = post("/api/sync/pull", elderlyToken, "{}");
    assertThat(elderlyPull.statusCode()).isEqualTo(200);
    assertThat(
            JsonPath.<List<Object>>read(
                elderlyPull.body(), "$.data.changes.custom_vital_types.created"))
        .isEmpty();
    assertThat(
            JsonPath.<List<Object>>read(elderlyPull.body(), "$.data.changes.vital_signs.created"))
        .isEmpty();

    // No clinical alerts may be created for custom vital signs.
    Integer alertsCount =
        jdbc.queryForObject(
            "SELECT count(*) FROM care_alerts WHERE elderly_id = :elderlyId",
            Map.of("elderlyId", elderlyA),
            Integer.class);
    assertThat(alertsCount).isZero();
  }

  @Test
  void duplicateCustomNameSameElderlyReturns409WithCanonicalWhileOtherElderlySucceeds()
      throws Exception {
    UUID canonicalId = UUID.randomUUID();
    long cursor1 = pullTimestamp(caregiver1Token);
    String first =
        customVitalPushBody(cursor1, canonicalId, elderlyA, caregiver1.getId(), "Dolor EVA", "");
    assertThat(post("/api/sync/push", caregiver1Token, first).statusCode()).isEqualTo(200);

    // Caregiver 2 tries offline with same name (case/space variant) for elderlyA -> 409 canonical.
    UUID duplicateId = UUID.randomUUID();
    long cursor2 = pullTimestamp(caregiver2Token);
    String dup =
        customVitalPushBody(
            cursor2, duplicateId, elderlyA, caregiver2.getId(), "  dolor  eva ", "");
    var dupResponse = post("/api/sync/push", caregiver2Token, dup);
    assertThat(dupResponse.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<String>read(dupResponse.body(), "$.data.conflicts[0].reason"))
        .isEqualTo("CUSTOM_VITAL_ALREADY_EXISTS");
    assertThat(JsonPath.<String>read(dupResponse.body(), "$.data.conflicts[0].canonical.id"))
        .isEqualTo(canonicalId.toString());

    // Caregiver 1 can create the same name for elderlyB -> 200 OK.
    UUID otherElderlyCustomId = UUID.randomUUID();
    String otherBody =
        customVitalPushBody(
            pullTimestamp(caregiver1Token),
            otherElderlyCustomId,
            elderlyB,
            caregiver1.getId(),
            "Dolor EVA",
            "");
    assertThat(post("/api/sync/push", caregiver1Token, otherBody).statusCode()).isEqualTo(200);
  }

  @Test
  void predefinedNamesAndPureCoordinatorCreatesAndVitalMutationsAreRejected() throws Exception {
    long cursor = pullTimestamp(caregiver1Token);

    // Predefined name rejected
    for (String reservedName : List.of("Tensión arterial", "Peso", "Pes", "Weight")) {
      String predefined =
          customVitalPushBody(
              cursor, UUID.randomUUID(), elderlyA, caregiver1.getId(), reservedName, "kg");
      assertThat(post("/api/sync/push", caregiver1Token, predefined).statusCode()).isEqualTo(400);
    }

    // Pure family coordinator cannot create custom vital types (403)
    String asCoordinator =
        customVitalPushBody(
            pullTimestamp(coordinatorToken),
            UUID.randomUUID(),
            elderlyA,
            coordinator.getId(),
            "Perímetro abdominal",
            "cm");
    assertThat(post("/api/sync/push", coordinatorToken, asCoordinator).statusCode()).isEqualTo(403);

    // Recorded custom vital sign is immutable: mutation rejected (400), identical replay accepted
    // (200)
    UUID customTypeId = UUID.randomUUID();
    UUID vitalId = UUID.randomUUID();
    String createCustomAndVital =
        """
        {
          "lastPulledAt": %d,
          "changes": {
            "custom_vital_types": {
              "created": [{
                "id": "%s",
                "elderly_id": "%s",
                "caregiver_id": "%s",
                "name": "Perímetro abdominal",
                "unit": "cm"
              }]
            },
            "vital_signs": {
              "created": [{
                "id": "%s",
                "elderly_id": "%s",
                "caregiver_id": "%s",
                "type": "CUSTOM",
                "value_primary": 92.5,
                "value_secondary": null,
                "unit": "cm",
                "measured_at": 1700000005000,
                "custom_vital_type_id": "%s",
                "custom_name": "Perímetro abdominal"
              }]
            }
          }
        }
        """
            .formatted(
                pullTimestamp(caregiver1Token),
                customTypeId,
                elderlyA,
                caregiver1.getId(),
                vitalId,
                elderlyA,
                caregiver1.getId(),
                customTypeId);
    assertThat(post("/api/sync/push", caregiver1Token, createCustomAndVital).statusCode())
        .isEqualTo(200);

    long postCursor = pullTimestamp(caregiver1Token);
    String mutateVital =
        """
        {
          "lastPulledAt": %d,
          "changes": {
            "vital_signs": {
              "updated": [{
                "id": "%s",
                "elderly_id": "%s",
                "caregiver_id": "%s",
                "type": "CUSTOM",
                "value_primary": 99.0,
                "value_secondary": null,
                "unit": "cm",
                "measured_at": 1700000005000,
                "custom_vital_type_id": "%s",
                "custom_name": "Perímetro abdominal"
              }]
            }
          }
        }
        """
            .formatted(postCursor, vitalId, elderlyA, caregiver1.getId(), customTypeId);
    assertThat(post("/api/sync/push", caregiver1Token, mutateVital).statusCode()).isEqualTo(400);

    String identicalReplay =
        mutateVital.replace("\"value_primary\": 99.0", "\"value_primary\": 92.5");
    assertThat(post("/api/sync/push", caregiver1Token, identicalReplay).statusCode())
        .isEqualTo(200);

    // Deleting a custom vital reading or custom vital type is rejected (400) and preserved in DB.
    String deleteCustomVital =
        """
        {
          "lastPulledAt": %d,
          "changes": {
            "vital_signs": {
              "deleted": ["%s"]
            }
          }
        }
        """
            .formatted(pullTimestamp(caregiver1Token), vitalId);
    assertThat(post("/api/sync/push", caregiver1Token, deleteCustomVital).statusCode())
        .isEqualTo(400);
    Integer activeCustomVital =
        jdbc.queryForObject(
            "SELECT count(*) FROM vital_signs WHERE id = :id AND deleted_at IS NULL",
            Map.of("id", vitalId),
            Integer.class);
    assertThat(activeCustomVital).isEqualTo(1);

    String deleteCustomType =
        """
        {
          "lastPulledAt": %d,
          "changes": {
            "custom_vital_types": {
              "deleted": ["%s"]
            }
          }
        }
        """
            .formatted(pullTimestamp(caregiver1Token), customTypeId);
    assertThat(post("/api/sync/push", caregiver1Token, deleteCustomType).statusCode())
        .isEqualTo(400);
    Integer activeCustomType =
        jdbc.queryForObject(
            "SELECT count(*) FROM custom_vital_types WHERE id = :id AND deleted_at IS NULL",
            Map.of("id", customTypeId),
            Integer.class);
    assertThat(activeCustomType).isEqualTo(1);

    // Predefined vital reading deletion is also rejected (400) and preserved in DB.
    UUID glucoseVitalId = UUID.randomUUID();
    String createGlucoseVital =
        """
        {
          "lastPulledAt": %d,
          "changes": {
            "vital_signs": {
              "created": [{
                "id": "%s",
                "elderly_id": "%s",
                "caregiver_id": "%s",
                "type": "GLUCOSE",
                "value_primary": 102.0,
                "value_secondary": null,
                "unit": "mg/dL",
                "measured_at": 1700000010000
              }]
            }
          }
        }
        """
            .formatted(
                pullTimestamp(caregiver1Token), glucoseVitalId, elderlyA, caregiver1.getId());
    assertThat(post("/api/sync/push", caregiver1Token, createGlucoseVital).statusCode())
        .isEqualTo(200);

    String deleteGlucoseVital =
        """
        {
          "lastPulledAt": %d,
          "changes": {
            "vital_signs": {
              "deleted": ["%s"]
            }
          }
        }
        """
            .formatted(pullTimestamp(caregiver1Token), glucoseVitalId);
    assertThat(post("/api/sync/push", caregiver1Token, deleteGlucoseVital).statusCode())
        .isEqualTo(400);
    Integer activeGlucoseVital =
        jdbc.queryForObject(
            "SELECT count(*) FROM vital_signs WHERE id = :id AND deleted_at IS NULL",
            Map.of("id", glucoseVitalId),
            Integer.class);
    assertThat(activeGlucoseVital).isEqualTo(1);
  }

  private String customVitalPushBody(
      long cursor, UUID id, UUID elderlyId, UUID caregiverId, String name, String unit) {
    return """
        {
          "lastPulledAt": %d,
          "changes": {
            "custom_vital_types": {
              "created": [{
                "id": "%s",
                "elderly_id": "%s",
                "caregiver_id": "%s",
                "name": "%s",
                "unit": "%s"
              }]
            }
          }
        }
        """
        .formatted(cursor, id, elderlyId, caregiverId, name, unit);
  }

  private User createUser(Role role) {
    User user =
        users.save(
            User.builder()
                .firstName("Custom")
                .lastName("Tester")
                .email(UUID.randomUUID() + "@custom-vitals.test")
                .passwordHash("no-login")
                .role(role)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private UUID createElderly(User owner) {
    Elderly saved =
        elderlies.save(
            Elderly.builder().firstName("Elder").lastName("Test").familyCoordinator(owner).build());
    elderlyIds.add(saved.getId());
    return saved.getId();
  }

  private long pullTimestamp(String bearerToken) throws Exception {
    return ((Number)
            JsonPath.read(post("/api/sync/pull", bearerToken, "{}").body(), "$.data.timestamp"))
        .longValue();
  }

  private HttpResponse<String> post(String path, String bearerToken, String body) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + bearerToken)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
  }
}
