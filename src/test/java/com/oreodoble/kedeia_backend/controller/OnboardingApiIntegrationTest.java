package com.oreodoble.kedeia_backend.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.oreodoble.kedeia_backend.model.CareMembership;
import com.oreodoble.kedeia_backend.model.User;
import com.oreodoble.kedeia_backend.model.enums.Role;
import com.oreodoble.kedeia_backend.repository.UserRepository;
import com.oreodoble.kedeia_backend.security.JwtService;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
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

  private User createIncompleteUser() {
    User user =
        userRepository.save(
            User.builder()
                .firstName("Onboard")
                .lastName("Test")
                .email(UUID.randomUUID() + "@test.kedeia.local")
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
