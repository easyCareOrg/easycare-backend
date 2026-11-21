package com.oreodoble.easycare_backend.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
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
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ElderlyOnboardingIntegrationTest {

  private static final HttpClient HTTP =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  @Value("${local.server.port}")
  private int port;

  @Autowired private UserRepository userRepository;
  @Autowired private JwtService jwtService;
  @Autowired private CareMembershipService careMembershipService;
  @Autowired private NamedParameterJdbcTemplate jdbc;

  private final List<UUID> userIds = new ArrayList<>();
  private final List<UUID> elderlyIds = new ArrayList<>();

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
  void inviteAndAcceptElderlyGrantsExclusiveRoleAndScopedPull() throws Exception {
    User coordinator = createIncompleteUser();
    String coordinatorToken = jwtService.generateToken(new UserPrincipal(coordinator));
    HttpResponse<String> circle =
        post(
            coordinatorToken,
            "/api/onboarding/create-circle",
            """
            {"firstName":"Ana","lastName":"Mayor","alsoCaregiver":false}
            """);
    assertThat(circle.statusCode()).isEqualTo(201);
    UUID elderlyId = UUID.fromString(JsonPath.read(circle.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);
    String freshCoordinatorToken = JsonPath.read(circle.body(), "$.data.auth.accessToken");

    HttpResponse<String> mixed =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["ELDERLY","CAREGIVER"]}
            """);
    assertThat(mixed.statusCode()).isEqualTo(400);

    HttpResponse<String> invitation =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["ELDERLY"]}
            """);
    assertThat(invitation.statusCode()).isEqualTo(201);
    String code = JsonPath.read(invitation.body(), "$.data.code");

    User elderlyUser = createIncompleteUser();
    String elderlyToken = jwtService.generateToken(new UserPrincipal(elderlyUser));
    HttpResponse<String> accepted =
        post(
            elderlyToken,
            "/api/onboarding/accept-invitation",
            """
            {"code": "%s"}
            """
                .formatted(code));
    assertThat(accepted.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<String>read(accepted.body(), "$.data.auth.role")).isEqualTo("ELDERLY");

    String membershipRoles =
        jdbc.queryForObject(
            """
            SELECT roles FROM care_memberships
            WHERE elderly_id = :elderlyId AND user_id = :userId AND deleted_at IS NULL
            """,
            Map.of("elderlyId", elderlyId, "userId", elderlyUser.getId()),
            String.class);
    assertThat(CareMembership.parseRoles(membershipRoles)).isEqualTo(Set.of(Role.ELDERLY));

    String access = JsonPath.read(accepted.body(), "$.data.auth.accessToken");
    HttpResponse<String> pull = post(access, "/api/sync/pull", "{\"lastPulledAt\": null}");
    assertThat(pull.statusCode()).isEqualTo(200);
    List<Map<String, Object>> elderlies =
        JsonPath.read(pull.body(), "$.data.changes.elderlies.created");
    assertThat(elderlies).hasSize(1);
    assertThat(elderlies.getFirst()).doesNotContainKey("sip_number");
    List<Map<String, Object>> memberships =
        JsonPath.read(pull.body(), "$.data.changes.care_memberships.created");
    assertThat(memberships).hasSize(1);
    assertThat(memberships.getFirst().get("user_id")).isEqualTo(elderlyUser.getId().toString());
    List<?> shifts = JsonPath.read(pull.body(), "$.data.changes.care_shifts.created");
    assertThat(shifts).isEmpty();

    HttpResponse<String> createCircle =
        post(
            access,
            "/api/onboarding/create-circle",
            """
            {"firstName":"Otro","lastName":"Circulo","alsoCaregiver":false}
            """);
    assertThat(createCircle.statusCode()).isEqualTo(400);

    HttpResponse<String> medications = get(access, "/api/elderlies/" + elderlyId + "/medications");
    assertThat(medications.statusCode()).isIn(403, 404);
  }

  @Test
  void usedExpiredAndOperationalAccountRules() throws Exception {
    User coordinator = createIncompleteUser();
    String coordinatorToken = jwtService.generateToken(new UserPrincipal(coordinator));
    HttpResponse<String> circle =
        post(
            coordinatorToken,
            "/api/onboarding/create-circle",
            """
            {"firstName":"Luis","lastName":"Mayor","alsoCaregiver":false}
            """);
    UUID elderlyId = UUID.fromString(JsonPath.read(circle.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);
    String freshCoordinatorToken = JsonPath.read(circle.body(), "$.data.auth.accessToken");

    HttpResponse<String> invitation =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["ELDERLY"]}
            """);
    String code = JsonPath.read(invitation.body(), "$.data.code");

    User elderlyUser = createIncompleteUser();
    String elderlyToken = jwtService.generateToken(new UserPrincipal(elderlyUser));
    assertThat(
            post(elderlyToken, "/api/onboarding/accept-invitation", "{\"code\":\"" + code + "\"}")
                .statusCode())
        .isEqualTo(200);
    assertThat(
            post(
                    jwtService.generateToken(new UserPrincipal(createIncompleteUser())),
                    "/api/onboarding/accept-invitation",
                    "{\"code\":\"" + code + "\"}")
                .statusCode())
        .isEqualTo(400);

    jdbc.update(
        "UPDATE care_invitations SET status='EXPIRED' WHERE code=:code", Map.of("code", code));

    User caregiver = createIncompleteUser();
    careMembershipService.upsertMembership(
        elderlyId, caregiver.getId(), MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    caregiver.setRole(Role.CAREGIVER);
    userRepository.save(caregiver);
    HttpResponse<String> caregiverInvite =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["ELDERLY"]}
            """);
    String elderlyCode = JsonPath.read(caregiverInvite.body(), "$.data.code");
    assertThat(
            post(
                    jwtService.generateToken(new UserPrincipal(caregiver)),
                    "/api/onboarding/accept-invitation",
                    "{\"code\":\"" + elderlyCode + "\"}")
                .statusCode())
        .isEqualTo(400);
  }

  @Test
  void concurrentElderlyAcceptOnlyOneWins() throws Exception {
    User coordinator = createIncompleteUser();
    String coordinatorToken = jwtService.generateToken(new UserPrincipal(coordinator));
    HttpResponse<String> circle =
        post(
            coordinatorToken,
            "/api/onboarding/create-circle",
            """
            {"firstName":"Concurrente","lastName":"Mayor","alsoCaregiver":false}
            """);
    UUID elderlyId = UUID.fromString(JsonPath.read(circle.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);
    String freshCoordinatorToken = JsonPath.read(circle.body(), "$.data.auth.accessToken");

    HttpResponse<String> invitation =
        post(
            freshCoordinatorToken,
            "/api/elderlies/" + elderlyId + "/invitations",
            """
            {"roles": ["ELDERLY"]}
            """);
    String code = JsonPath.read(invitation.body(), "$.data.code");

    User a = createIncompleteUser();
    User b = createIncompleteUser();
    String tokenA = jwtService.generateToken(new UserPrincipal(a));
    String tokenB = jwtService.generateToken(new UserPrincipal(b));

    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Callable<Integer> acceptA =
          () ->
              post(tokenA, "/api/onboarding/accept-invitation", "{\"code\":\"" + code + "\"}")
                  .statusCode();
      Callable<Integer> acceptB =
          () ->
              post(tokenB, "/api/onboarding/accept-invitation", "{\"code\":\"" + code + "\"}")
                  .statusCode();
      Future<Integer> fa = pool.submit(acceptA);
      Future<Integer> fb = pool.submit(acceptB);
      List<Integer> statuses = List.of(fa.get(), fb.get());
      assertThat(statuses).contains(200);
      assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }

    Integer activeCount =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM care_memberships
            WHERE elderly_id = :elderlyId
              AND status = 'ACTIVE'
              AND deleted_at IS NULL
              AND roles LIKE '%ELDERLY%'
            """,
            Map.of("elderlyId", elderlyId), Integer.class);
    assertThat(activeCount).isEqualTo(1);
  }

  @Test
  void sameAccountTwoElderlyInviteCodesOnlyOneActiveMembership() throws Exception {
    User coordinatorA = createIncompleteUser();
    User coordinatorB = createIncompleteUser();
    HttpResponse<String> circleA =
        post(
            jwtService.generateToken(new UserPrincipal(coordinatorA)),
            "/api/onboarding/create-circle",
            "{\"firstName\":\"A\",\"lastName\":\"Uno\",\"alsoCaregiver\":false}");
    HttpResponse<String> circleB =
        post(
            jwtService.generateToken(new UserPrincipal(coordinatorB)),
            "/api/onboarding/create-circle",
            "{\"firstName\":\"B\",\"lastName\":\"Dos\",\"alsoCaregiver\":false}");
    UUID elderlyA = UUID.fromString(JsonPath.read(circleA.body(), "$.data.elderlyId"));
    UUID elderlyB = UUID.fromString(JsonPath.read(circleB.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyA);
    elderlyIds.add(elderlyB);
    String coordTokenA = JsonPath.read(circleA.body(), "$.data.auth.accessToken");
    String coordTokenB = JsonPath.read(circleB.body(), "$.data.auth.accessToken");
    String codeA =
        JsonPath.read(
            post(
                    coordTokenA,
                    "/api/elderlies/" + elderlyA + "/invitations",
                    "{\"roles\":[\"ELDERLY\"]}")
                .body(),
            "$.data.code");
    String codeB =
        JsonPath.read(
            post(
                    coordTokenB,
                    "/api/elderlies/" + elderlyB + "/invitations",
                    "{\"roles\":[\"ELDERLY\"]}")
                .body(),
            "$.data.code");

    User invitee = createIncompleteUser();
    String inviteeToken = jwtService.generateToken(new UserPrincipal(invitee));
    assertThat(
            post(inviteeToken, "/api/onboarding/accept-invitation", "{\"code\":\"" + codeA + "\"}")
                .statusCode())
        .isEqualTo(200);
    assertThat(
            post(inviteeToken, "/api/onboarding/accept-invitation", "{\"code\":\"" + codeB + "\"}")
                .statusCode())
        .isEqualTo(400);

    Integer active =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM care_memberships
            WHERE user_id = :userId AND status = 'ACTIVE' AND deleted_at IS NULL
              AND roles LIKE '%ELDERLY%'
            """,
            Map.of("userId", invitee.getId()), Integer.class);
    assertThat(active).isEqualTo(1);
  }

  @Test
  void coordinatorRevokesElderlyMembershipViaSyncAndIncrementalPullClearsScope() throws Exception {
    User coordinator = createIncompleteUser();
    HttpResponse<String> circle =
        post(
            jwtService.generateToken(new UserPrincipal(coordinator)),
            "/api/onboarding/create-circle",
            "{\"firstName\":\"Rev\",\"lastName\":\"Mayor\",\"alsoCaregiver\":false}");
    UUID elderlyId = UUID.fromString(JsonPath.read(circle.body(), "$.data.elderlyId"));
    elderlyIds.add(elderlyId);
    String coordToken = JsonPath.read(circle.body(), "$.data.auth.accessToken");
    String code =
        JsonPath.read(
            post(
                    coordToken,
                    "/api/elderlies/" + elderlyId + "/invitations",
                    "{\"roles\":[\"ELDERLY\"]}")
                .body(),
            "$.data.code");
    User elderlyUser = createIncompleteUser();
    HttpResponse<String> accepted =
        post(
            jwtService.generateToken(new UserPrincipal(elderlyUser)),
            "/api/onboarding/accept-invitation",
            "{\"code\":\"" + code + "\"}");
    assertThat(accepted.statusCode()).isEqualTo(200);
    String elderlyAccess = JsonPath.read(accepted.body(), "$.data.auth.accessToken");

    String membershipId =
        jdbc.queryForObject(
            """
            SELECT id::text FROM care_memberships
            WHERE elderly_id = :elderlyId AND user_id = :userId AND deleted_at IS NULL
            """,
            Map.of("elderlyId", elderlyId, "userId", elderlyUser.getId()),
            String.class);

    long cursor =
        ((Number)
                JsonPath.read(post(coordToken, "/api/sync/pull", "{}").body(), "$.data.timestamp"))
            .longValue();
    String revoke =
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"care_memberships\":{\"updated\":[{"
            + "\"id\":\""
            + membershipId
            + "\",\"elderly_id\":\""
            + elderlyId
            + "\",\"user_id\":\""
            + elderlyUser.getId()
            + "\",\"roles\":\"[\\\"ELDERLY\\\"]\",\"status\":\"REVOKED\"}]}}}";
    assertThat(post(coordToken, "/api/sync/push", revoke).statusCode()).isEqualTo(200);

    HttpResponse<String> incremental =
        post(elderlyAccess, "/api/sync/pull", "{\"lastPulledAt\":" + cursor + "}");
    assertThat(incremental.statusCode()).isEqualTo(200);
    List<String> deletedMemberships =
        JsonPath.read(incremental.body(), "$.data.changes.care_memberships.deleted");
    assertThat(deletedMemberships).contains(membershipId);

    assertThat(
            post(
                    elderlyAccess,
                    "/api/onboarding/create-circle",
                    "{\"firstName\":\"No\",\"lastName\":\"Puede\",\"alsoCaregiver\":false}")
                .statusCode())
        .isEqualTo(400);
  }

  @Test
  void registerCannotSelfAssignElderly() throws Exception {
    HttpResponse<String> response =
        post(
            null,
            "/api/auth/register",
            """
            {
              "firstName":"Auto",
              "lastName":"Elderly",
              "email":"%s@test.local",
              "password":"password123",
              "role":"ELDERLY"
            }
            """
                .formatted(UUID.randomUUID()));
    assertThat(response.statusCode()).isEqualTo(400);
  }

  private User createIncompleteUser() {
    User user =
        userRepository.save(
            User.builder()
                .firstName("Onboard")
                .lastName("Test")
                .email(UUID.randomUUID() + "@elderly.test")
                .passwordHash("no-login")
                .onboardingComplete(false)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private HttpResponse<String> get(String token, String path) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String token, String path, String body) throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }
}
