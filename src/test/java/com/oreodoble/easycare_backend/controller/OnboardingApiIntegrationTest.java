package com.oreodoble.easycare_backend.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.UserRepository;
import com.oreodoble.easycare_backend.security.JwtService;
import com.oreodoble.easycare_backend.security.UserPrincipal;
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
class OnboardingApiIntegrationTest {

  private static final HttpClient HTTP =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  @Value("${local.server.port}")
  private int port;

  @Autowired private UserRepository userRepository;
  @Autowired private JwtService jwtService;
  @Autowired private NamedParameterJdbcTemplate jdbc;

  private final List<UUID> userIds = new ArrayList<>();
  private final List<UUID> elderlyIds = new ArrayList<>();

  @BeforeEach
  void setUp() {
    // no shared fixtures — each test creates its own users
  }

  @AfterEach
  void cleanUp() {
    if (elderlyIds.isEmpty() && userIds.isEmpty()) {
      return;
    }
    Map<String, Object> params =
        Map.of(
            "elderlies",
            elderlyIds.isEmpty() ? List.of(UUID.randomUUID()) : elderlyIds,
            "users",
            userIds.isEmpty() ? List.of(UUID.randomUUID()) : userIds);
    jdbc.update("DELETE FROM care_invitations WHERE elderly_id IN (:elderlies)", params);
    jdbc.update("DELETE FROM care_invitations WHERE created_by_user_id IN (:users)", params);
    jdbc.update("DELETE FROM care_invitations WHERE accepted_by_user_id IN (:users)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:elderlies)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:elderlies)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:elderlies)", params);
    jdbc.update("DELETE FROM refresh_tokens WHERE user_id IN (:users)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void createCircleWithAlsoCaregiverKeepsDualRolesAndAssignment() throws Exception {
    User coordinator = createIncompleteUser();
    String token = jwtService.generateToken(new UserPrincipal(coordinator));

    HttpResponse<String> response =
        post(
            token,
            "/api/onboarding/create-circle",
            """
            {
              "firstName": "María",
              "lastName": "López",
              "birthDate": "1940-05-12",
              "bloodType": "A+",
              "allergies": "Penicilina",
              "alsoCaregiver": true
            }
            """);

    assertThat(response.statusCode()).isEqualTo(201);
    UUID elderlyId = UUID.fromString(JsonPath.read(response.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);

    assertThat(JsonPath.<Boolean>read(response.body(), "$.data.auth.onboardingComplete")).isTrue();
    assertThat(JsonPath.<String>read(response.body(), "$.data.auth.role"))
        .isEqualTo("FAMILY_COORDINATOR");

    User refreshed = userRepository.findById(coordinator.getId()).orElseThrow();
    assertThat(refreshed.isOnboardingComplete()).isTrue();
    assertThat(refreshed.getRole()).isEqualTo(Role.FAMILY_COORDINATOR);

    String rolesJson =
        jdbc.queryForObject(
            """
            SELECT roles FROM care_memberships
            WHERE elderly_id = :elderlyId AND user_id = :userId AND deleted_at IS NULL
            """,
            Map.of("elderlyId", elderlyId, "userId", coordinator.getId()),
            String.class);
    assertThat(CareMembership.parseRoles(rolesJson))
        .containsExactlyInAnyOrder(Role.CAREGIVER, Role.FAMILY_COORDINATOR);

    Integer assignmentCount =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM caregiver_assignments
            WHERE elderly_id = :elderlyId AND caregiver_id = :userId
              AND status = 'ACTIVE' AND deleted_at IS NULL
            """,
            Map.of("elderlyId", elderlyId, "userId", coordinator.getId()),
            Integer.class);
    assertThat(assignmentCount).isEqualTo(1);
  }

  @Test
  void inviteAndAcceptInvitationCompletesOnboardingAndAppearsInSyncPull() throws Exception {
    User coordinator = createIncompleteUser();
    String coordinatorToken = jwtService.generateToken(new UserPrincipal(coordinator));

    HttpResponse<String> circle =
        post(
            coordinatorToken,
            "/api/onboarding/create-circle",
            """
            {
              "firstName": "Pedro",
              "lastName": "Ruiz",
              "alsoCaregiver": false
            }
            """);
    assertThat(circle.statusCode()).isEqualTo(201);
    UUID elderlyId = UUID.fromString(JsonPath.read(circle.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);
    String freshCoordinatorToken = JsonPath.read(circle.body(), "$.data.auth.accessToken");

    HttpResponse<String> invitation =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["CAREGIVER"]}
            """);
    assertThat(invitation.statusCode()).isEqualTo(201);
    String code = JsonPath.read(invitation.body(), "$.data.code");
    assertThat(code).hasSize(6);

    User invitee = createIncompleteUser();
    String inviteeToken = jwtService.generateToken(new UserPrincipal(invitee));

    HttpResponse<String> accepted =
        post(
            inviteeToken,
            "/api/onboarding/accept-invitation",
            """
            {"code": "%s"}
            """
                .formatted(code));
    assertThat(accepted.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<Boolean>read(accepted.body(), "$.data.auth.onboardingComplete")).isTrue();
    assertThat(JsonPath.<String>read(accepted.body(), "$.data.auth.role")).isEqualTo("CAREGIVER");

    User refreshedInvitee = userRepository.findById(invitee.getId()).orElseThrow();
    assertThat(refreshedInvitee.isOnboardingComplete()).isTrue();
    assertThat(refreshedInvitee.getRole()).isEqualTo(Role.CAREGIVER);

    String membershipRoles =
        jdbc.queryForObject(
            """
            SELECT roles FROM care_memberships
            WHERE elderly_id = :elderlyId AND user_id = :userId AND deleted_at IS NULL
            """,
            Map.of("elderlyId", elderlyId, "userId", invitee.getId()),
            String.class);
    assertThat(CareMembership.parseRoles(membershipRoles)).isEqualTo(Set.of(Role.CAREGIVER));

    Integer assignmentCount =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM caregiver_assignments
            WHERE elderly_id = :elderlyId AND caregiver_id = :userId
              AND status = 'ACTIVE' AND deleted_at IS NULL
            """,
            Map.of("elderlyId", elderlyId, "userId", invitee.getId()),
            Integer.class);
    assertThat(assignmentCount).isEqualTo(1);

    String inviteeAccessToken = JsonPath.read(accepted.body(), "$.data.auth.accessToken");
    HttpResponse<String> pull =
        post(inviteeAccessToken, "/api/sync/pull", "{\"lastPulledAt\": null}");
    assertThat(pull.statusCode()).isEqualTo(200);

    List<Map<String, Object>> createdElderlies =
        JsonPath.read(pull.body(), "$.data.changes.elderlies.created");
    List<Map<String, Object>> updatedElderlies =
        JsonPath.read(pull.body(), "$.data.changes.elderlies.updated");
    boolean found =
        streamIds(createdElderlies).contains(elderlyId.toString())
            || streamIds(updatedElderlies).contains(elderlyId.toString());
    assertThat(found).isTrue();

    List<Map<String, Object>> createdMemberships =
        JsonPath.read(pull.body(), "$.data.changes.care_memberships.created");
    List<Map<String, Object>> updatedMemberships =
        JsonPath.read(pull.body(), "$.data.changes.care_memberships.updated");
    boolean membershipFound =
        containsMembership(createdMemberships, elderlyId, invitee.getId())
            || containsMembership(updatedMemberships, elderlyId, invitee.getId());
    assertThat(membershipFound).isTrue();
  }

  @Test
  void deleteAccountRemovesUserAndOwnedCircleAllowingReonboarding() throws Exception {
    User coordinator = createIncompleteUser();
    String coordinatorToken = jwtService.generateToken(new UserPrincipal(coordinator));

    HttpResponse<String> circle =
        post(
            coordinatorToken,
            "/api/onboarding/create-circle",
            """
            {
              "firstName": "Rosa",
              "lastName": "Martín",
              "alsoCaregiver": true
            }
            """);
    assertThat(circle.statusCode()).isEqualTo(201);
    UUID elderlyId = UUID.fromString(JsonPath.read(circle.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);
    String freshToken = JsonPath.read(circle.body(), "$.data.auth.accessToken");

    HttpRequest deleteRequest =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/onboarding/account"))
            .header("Authorization", "Bearer " + freshToken)
            .DELETE()
            .build();
    HttpResponse<String> deleted = HTTP.send(deleteRequest, HttpResponse.BodyHandlers.ofString());

    assertThat(deleted.statusCode()).isEqualTo(200);
    assertThat(userRepository.findById(coordinator.getId())).isEmpty();

    Integer remainingElderly =
        jdbc.queryForObject(
            "SELECT count(*) FROM elderlies WHERE id = :id",
            Map.of("id", elderlyId),
            Integer.class);
    assertThat(remainingElderly).isZero();
  }

  @Test
  void coordinatorCanListAndRevokePendingInvitationsWhileCaregiverIsForbidden() throws Exception {
    User coordinator = createIncompleteUser();
    String coordinatorToken = jwtService.generateToken(new UserPrincipal(coordinator));

    HttpResponse<String> circle =
        post(
            coordinatorToken,
            "/api/onboarding/create-circle",
            """
            {
              "firstName": "Carmen",
              "lastName": "Vega",
              "alsoCaregiver": false
            }
            """);
    assertThat(circle.statusCode()).isEqualTo(201);
    UUID elderlyId = UUID.fromString(JsonPath.read(circle.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);
    String freshCoordinatorToken = JsonPath.read(circle.body(), "$.data.auth.accessToken");

    HttpResponse<String> createdInvite =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["CAREGIVER"]}
            """);
    assertThat(createdInvite.statusCode()).isEqualTo(201);
    UUID invitationId = UUID.fromString(JsonPath.read(createdInvite.body(), "$.data.id"));
    String code = JsonPath.read(createdInvite.body(), "$.data.code");

    // Creator cannot redeem their own code
    HttpResponse<String> selfRedeem =
        post(
            freshCoordinatorToken,
            "/api/onboarding/accept-invitation",
            """
            {"code": "%s"}
            """
                .formatted(code));
    assertThat(selfRedeem.statusCode()).isEqualTo(400);

    // Coordinator sees the pending invitation
    HttpResponse<String> listResponse =
        get(freshCoordinatorToken, "/api/elderlies/" + elderlyId + "/invitations");
    assertThat(listResponse.statusCode()).isEqualTo(200);
    List<Map<String, Object>> pending = JsonPath.read(listResponse.body(), "$.data");
    assertThat(pending).hasSize(1);
    assertThat(pending.getFirst().get("id")).isEqualTo(invitationId.toString());

    // Create a second invitation for a caregiver to join so we can verify 403 on GET/DELETE
    HttpResponse<String> caregiverInvite =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["CAREGIVER"]}
            """);
    String caregiverCode = JsonPath.read(caregiverInvite.body(), "$.data.code");
    User caregiver = createIncompleteUser();
    HttpResponse<String> caregiverAccepted =
        post(
            jwtService.generateToken(new UserPrincipal(caregiver)),
            "/api/onboarding/accept-invitation",
            """
            {"code": "%s"}
            """
                .formatted(caregiverCode));
    assertThat(caregiverAccepted.statusCode()).isEqualTo(200);
    String caregiverToken = JsonPath.read(caregiverAccepted.body(), "$.data.auth.accessToken");

    assertThat(get(caregiverToken, "/api/elderlies/" + elderlyId + "/invitations").statusCode())
        .isEqualTo(403);
    assertThat(
            delete(caregiverToken, "/api/elderlies/" + elderlyId + "/invitations/" + invitationId)
                .statusCode())
        .isEqualTo(403);

    // Coordinator cancels the pending invitation
    HttpResponse<String> revoked =
        delete(
            freshCoordinatorToken, "/api/elderlies/" + elderlyId + "/invitations/" + invitationId);
    assertThat(revoked.statusCode()).isEqualTo(200);

    HttpResponse<String> listAfterRevoke =
        get(freshCoordinatorToken, "/api/elderlies/" + elderlyId + "/invitations");
    assertThat(JsonPath.<List<Object>>read(listAfterRevoke.body(), "$.data")).isEmpty();

    // Cancelled code can no longer be redeemed
    User anotherInvitee = createIncompleteUser();
    HttpResponse<String> acceptRevoked =
        post(
            jwtService.generateToken(new UserPrincipal(anotherInvitee)),
            "/api/onboarding/accept-invitation",
            """
            {"code": "%s"}
            """
                .formatted(code));
    assertThat(acceptRevoked.statusCode()).isEqualTo(400);
  }

  @Test
  void coordinatorCanUpdateElderlyMedicalCardAndJoinExistingCircleSyncsSnapshot() throws Exception {
    // Circle 1 created first (older updated_at)
    User coordinatorA = createIncompleteUser();
    HttpResponse<String> circleA =
        post(
            jwtService.generateToken(new UserPrincipal(coordinatorA)),
            "/api/onboarding/create-circle",
            """
            {
              "firstName": "Antonio",
              "lastName": "Gómez",
              "birthDate": "1938-03-10",
              "bloodType": "O+",
              "allergies": "Polen",
              "alsoCaregiver": false
            }
            """);
    assertThat(circleA.statusCode()).isEqualTo(201);
    UUID elderlyA = UUID.fromString(JsonPath.read(circleA.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyA);
    String tokenA = JsonPath.read(circleA.body(), "$.data.auth.accessToken");

    HttpResponse<String> inviteToA =
        post(
            tokenA,
            "/api/elderlies/" + elderlyA + "/invitations",
            """
            {"roles": ["CAREGIVER"]}
            """);
    String codeToA = JsonPath.read(inviteToA.body(), "$.data.code");

    // User B already has Circle B and has already synced (so B has lastPulledAt >
    // elderlyA.updated_at)
    User userB = createIncompleteUser();
    HttpResponse<String> circleB =
        post(
            jwtService.generateToken(new UserPrincipal(userB)),
            "/api/onboarding/create-circle",
            """
            {
              "firstName": "Luisa",
              "lastName": "Pardo",
              "alsoCaregiver": true
            }
            """);
    assertThat(circleB.statusCode()).isEqualTo(201);
    UUID elderlyB = UUID.fromString(JsonPath.read(circleB.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyB);
    String tokenB = JsonPath.read(circleB.body(), "$.data.auth.accessToken");

    HttpResponse<String> firstPullB = post(tokenB, "/api/sync/pull", "{\"lastPulledAt\": null}");
    long cursorB = ((Number) JsonPath.read(firstPullB.body(), "$.data.timestamp")).longValue();

    // User B joins older Circle A in-app
    HttpResponse<String> joinedA =
        post(
            tokenB,
            "/api/onboarding/accept-invitation",
            """
            {"code": "%s"}
            """
                .formatted(codeToA));
    assertThat(joinedA.statusCode()).isEqualTo(200);
    String refreshedTokenB = JsonPath.read(joinedA.body(), "$.data.auth.accessToken");

    // Incremental pull for B must include elderlyA even though elderlyA was created before cursorB
    HttpResponse<String> incrementalPullB =
        post(refreshedTokenB, "/api/sync/pull", "{\"lastPulledAt\": " + cursorB + "}");
    assertThat(incrementalPullB.statusCode()).isEqualTo(200);
    List<Map<String, Object>> createdElderliesB =
        JsonPath.read(incrementalPullB.body(), "$.data.changes.elderlies.created");
    assertThat(streamIds(createdElderliesB)).contains(elderlyA.toString());

    // Caregiver B cannot edit elderlyA medical card (403)
    HttpResponse<String> forbiddenUpdate =
        put(
            refreshedTokenB,
            "/api/elderlies/" + elderlyA,
            """
            {
              "firstName": "Antonio",
              "lastName": "Gómez",
              "birthDate": "1938-03-10",
              "bloodType": "AB-",
              "allergies": "Ibuprofeno"
            }
            """);
    assertThat(forbiddenUpdate.statusCode()).isEqualTo(403);

    // Coordinator A updates elderlyA medical card
    long cursorBeforeUpdate =
        ((Number) JsonPath.read(incrementalPullB.body(), "$.data.timestamp")).longValue();
    HttpResponse<String> updated =
        put(
            tokenA,
            "/api/elderlies/" + elderlyA,
            """
            {
              "firstName": "Antonio José",
              "lastName": "Gómez",
              "birthDate": "1938-03-10",
              "bloodType": "AB-",
              "allergies": "Ibuprofeno, Penicilina"
            }
            """);
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<String>read(updated.body(), "$.data.firstName")).isEqualTo("Antonio José");
    assertThat(JsonPath.<String>read(updated.body(), "$.data.bloodType")).isEqualTo("AB-");
    assertThat(JsonPath.<String>read(updated.body(), "$.data.allergies"))
        .isEqualTo("Ibuprofeno, Penicilina");

    // Incremental pull delivers updated elderly fields to Caregiver B
    HttpResponse<String> pullAfterUpdate =
        post(refreshedTokenB, "/api/sync/pull", "{\"lastPulledAt\": " + cursorBeforeUpdate + "}");
    List<Map<String, Object>> updatedElderlies =
        JsonPath.read(pullAfterUpdate.body(), "$.data.changes.elderlies.updated");
    assertThat(updatedElderlies)
        .anySatisfy(
            row -> {
              assertThat(row.get("id")).isEqualTo(elderlyA.toString());
              assertThat(row.get("first_name")).isEqualTo("Antonio José");
              assertThat(row.get("blood_type")).isEqualTo("AB-");
              assertThat(row.get("allergies")).isEqualTo("Ibuprofeno, Penicilina");
            });
  }

  private User createIncompleteUser() {
    User user =
        userRepository.save(
            User.builder()
                .firstName("Onboard")
                .lastName("Test")
                .email(UUID.randomUUID() + "@test.easycare.local")
                .passwordHash("no-login")
                .role(null)
                .onboardingComplete(false)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private static List<String> streamIds(List<Map<String, Object>> rows) {
    return rows.stream().map(row -> String.valueOf(row.get("id"))).toList();
  }

  private static boolean containsMembership(
      List<Map<String, Object>> rows, UUID elderlyId, UUID userId) {
    return rows.stream()
        .anyMatch(
            row ->
                elderlyId.toString().equals(String.valueOf(row.get("elderly_id")))
                    && userId.toString().equals(String.valueOf(row.get("user_id"))));
  }

  private HttpResponse<String> get(String token, String path) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> delete(String token, String path) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).DELETE();
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> put(String token, String path, String json) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(json));
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String token, String path, String json) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json));
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }
}
