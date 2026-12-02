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
class SyncPantryIntegrationTest {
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
    useToken(caregiverId);
  }

  @AfterEach
  void cleanUp() {
    var params = Map.of("ids", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM pantry_items WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void pushCreatesPendingItemWithServerSetAddedBy() throws Exception {
    UUID id = UUID.randomUUID();
    String forged = item(id, "Pañales", null, "PENDING", coordinatorId);
    assertThat(push("created", forged).statusCode()).isEqualTo(200);

    Map<String, Object> pulled = pulled(id);
    assertThat(pulled.get("name")).isEqualTo("Pañales");
    assertThat(pulled.get("status")).isEqualTo("PENDING");
    assertThat(pulled.get("added_by")).isEqualTo(caregiverId.toString());
    assertThat(pulled.get("bought_by")).isNull();
    assertThat(pulled.get("bought_at")).isNull();
  }

  @Test
  void pushBoughtSetsBoughtByAndBoughtAt() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "Leche", null, "PENDING", null)).statusCode())
        .isEqualTo(200);

    useToken(coordinatorId);
    assertThat(push("updated", item(id, "Leche", null, "BOUGHT", caregiverId)).statusCode())
        .isEqualTo(200);

    Map<String, Object> pulled = pulled(id);
    assertThat(pulled.get("status")).isEqualTo("BOUGHT");
    assertThat(pulled.get("added_by")).isEqualTo(caregiverId.toString());
    assertThat(pulled.get("bought_by")).isEqualTo(coordinatorId.toString());
    assertThat(pulled.get("bought_at")).isNotNull();
  }

  @Test
  void pushPendingClearsBoughtFields() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "Arroz", null, "BOUGHT", null)).statusCode())
        .isEqualTo(200);
    assertThat(pulled(id).get("bought_by")).isEqualTo(caregiverId.toString());

    assertThat(push("updated", item(id, "Arroz", null, "PENDING", null)).statusCode())
        .isEqualTo(200);

    Map<String, Object> pulled = pulled(id);
    assertThat(pulled.get("status")).isEqualTo("PENDING");
    assertThat(pulled.get("bought_by")).isNull();
    assertThat(pulled.get("bought_at")).isNull();
  }

  @Test
  void rejectsBlankName() throws Exception {
    UUID id = UUID.randomUUID();
    var response = push("created", item(id, "   ", null, "PENDING", null));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("El nombre del producto es obligatorio.");
    assertThat(count(id)).isZero();
  }

  @Test
  void rejectsNameLongerThan120() throws Exception {
    UUID id = UUID.randomUUID();
    var response = push("created", item(id, "a".repeat(121), null, "PENDING", null));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("El nombre no puede superar 120 caracteres.");
    assertThat(count(id)).isZero();
  }

  @Test
  void acceptsNameOfExactly120() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "a".repeat(120), null, "PENDING", null)).statusCode())
        .isEqualTo(200);
    assertThat(count(id)).isEqualTo(1);
  }

  @Test
  void blankNoteIsStoredAsNull() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "Pan", "   ", "PENDING", null)).statusCode())
        .isEqualTo(200);
    assertThat(pulled(id).get("note")).isNull();
  }

  @Test
  void nonMemberCannotPush() throws Exception {
    useToken(outsiderId);
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "Pan", null, "PENDING", null)).statusCode()).isEqualTo(404);
    assertThat(count(id)).isZero();
  }

  @Test
  void lastWriteWinsOnConcurrentEdit() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "Aceite", null, "PENDING", null)).statusCode())
        .isEqualTo(200);

    // Dos cuidadores editan a la vez; el servidor aplica en orden de llegada con su propio reloj.
    long older = System.currentTimeMillis() - 60_000;
    long newer = System.currentTimeMillis();
    assertThat(
            push("updated", withUpdatedAt(item(id, "Aceite viejo", null, "PENDING", null), older))
                .statusCode())
        .isEqualTo(200);
    useToken(coordinatorId);
    assertThat(
            push("updated", withUpdatedAt(item(id, "Aceite nuevo", null, "PENDING", null), newer))
                .statusCode())
        .isEqualTo(200);

    assertThat(pulled(id).get("name")).isEqualTo("Aceite nuevo");
    assertThat(count(id)).isEqualTo(1);
  }

  @Test
  void statusIsCaseInsensitive() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "Sal", null, "bought", null)).statusCode()).isEqualTo(200);
    assertThat(pulled(id).get("status")).isEqualTo("BOUGHT");
  }

  @Test
  void rejectsUnknownStatus() throws Exception {
    UUID id = UUID.randomUUID();
    var response = push("created", item(id, "Sal", null, "DONE", null));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("Estado de producto no válido.");
    assertThat(count(id)).isZero();
  }

  @Test
  void storesQuantityUnitAndBrand() throws Exception {
    UUID id = UUID.randomUUID();
    var response =
        push("created", itemWith(id, "\"quantity\":2,\"unit\":\"package\",\"brand\":\"Dodot\""));
    assertThat(response.statusCode()).isEqualTo(200);

    Map<String, Object> pulled = pulled(id);
    assertThat(pulled.get("quantity")).isInstanceOf(Number.class);
    assertThat(((Number) pulled.get("quantity")).doubleValue()).isEqualTo(2.0);
    assertThat(pulled.get("unit")).isEqualTo("package");
    assertThat(pulled.get("brand")).isEqualTo("Dodot");
  }

  @Test
  void acceptsDecimalQuantity() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", itemWith(id, "\"quantity\":1.5")).statusCode()).isEqualTo(200);
    assertThat(((Number) pulled(id).get("quantity")).doubleValue()).isEqualTo(1.5);
  }

  @Test
  void acceptsQuantityWithTrailingZeroAndMaximum() throws Exception {
    UUID id = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    assertThat(push("created", itemWith(id, "\"quantity\":1.50")).statusCode()).isEqualTo(200);
    assertThat(push("created", itemWith(other, "\"quantity\":9999.99")).statusCode())
        .isEqualTo(200);
    assertThat(((Number) pulled(other).get("quantity")).doubleValue()).isEqualTo(9999.99);
  }

  @Test
  void rejectsMissingQuantity() throws Exception {
    UUID id = UUID.randomUUID();
    var response = push("created", itemWith(id, ""));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("La cantidad es obligatoria.");
    assertThat(count(id)).isZero();
  }

  @Test
  void rejectsNullQuantity() throws Exception {
    UUID id = UUID.randomUUID();
    var response = push("created", itemWith(id, "\"quantity\":null"));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("La cantidad es obligatoria.");
    assertThat(count(id)).isZero();
  }

  @Test
  void legacyRowWithNullQuantityCanChangeStatus() throws Exception {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO pantry_items (id, elderly_id, name, status, added_by, created_at, updated_at)"
            + " VALUES (:id, :elderly, 'Toallitas', 'PENDING', :user, now(), now())",
        Map.of("id", id, "elderly", elderly, "user", caregiverId));

    var response =
        push("updated", build(id, "Toallitas", null, "BOUGHT", null, "\"quantity\":null"));
    assertThat(response.statusCode()).isEqualTo(200);

    Map<String, Object> pulled = pulled(id);
    assertThat(pulled.get("status")).isEqualTo("BOUGHT");
    assertThat(pulled.get("quantity")).isNull();
  }

  @Test
  void newRowWithNullQuantityIsRejected() throws Exception {
    UUID id = UUID.randomUUID();
    var response = push("created", itemWith(id, "\"quantity\":null"));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("La cantidad es obligatoria.");
  }

  @Test
  void existingRowWithQuantityRejectsNullQuantity() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(push("created", item(id, "Leche", null, "PENDING", null)).statusCode())
        .isEqualTo(200);

    var response = push("updated", build(id, "Leche", null, "PENDING", null, "\"quantity\":null"));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("La cantidad es obligatoria.");
  }

  @Test
  void rejectsInvalidQuantities() throws Exception {
    for (String quantity : List.of("0", "-1", "1.234", "10000", "\"abc\"", "\"2\"")) {
      UUID id = UUID.randomUUID();
      var response = push("created", itemWith(id, "\"quantity\":" + quantity));
      assertThat(response.statusCode()).as("quantity " + quantity).isEqualTo(400);
      assertThat(response.body())
          .as("quantity " + quantity)
          .contains(
              "La cantidad debe ser un número mayor que 0, con hasta 2 decimales y como máximo"
                  + " 9999,99.");
      assertThat(count(id)).isZero();
    }
  }

  @Test
  void rejectsUnitLongerThan30() throws Exception {
    UUID id = UUID.randomUUID();
    var response =
        push("created", itemWith(id, "\"quantity\":1,\"unit\":\"" + "u".repeat(31) + "\""));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("La unidad no puede superar 30 caracteres.");
    assertThat(count(id)).isZero();
  }

  @Test
  void rejectsBrandLongerThan80() throws Exception {
    UUID id = UUID.randomUUID();
    var response =
        push("created", itemWith(id, "\"quantity\":1,\"brand\":\"" + "b".repeat(81) + "\""));
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("La marca no puede superar 80 caracteres.");
    assertThat(count(id)).isZero();
  }

  @Test
  void blankUnitAndBrandAreStoredAsNull() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(
            push("created", itemWith(id, "\"quantity\":1,\"unit\":\"  \",\"brand\":\"   \""))
                .statusCode())
        .isEqualTo(200);
    Map<String, Object> pulled = pulled(id);
    assertThat(pulled.get("unit")).isNull();
    assertThat(pulled.get("brand")).isNull();
  }

  private void useToken(UUID userId) {
    token = jwt.generateToken(new UserPrincipal(users.findById(userId).orElseThrow()));
  }

  private User user(Role role) {
    User user =
        users.save(
            User.builder()
                .firstName("Pantry")
                .lastName("Test")
                .email(UUID.randomUUID() + "@pantry.test")
                .passwordHash("no-login")
                .role(role)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private UUID elderly(User owner) {
    Elderly saved =
        elderlies.save(
            Elderly.builder()
                .firstName("Pantry")
                .lastName("Test")
                .familyCoordinator(owner)
                .build());
    elderlyIds.add(saved.getId());
    return saved.getId();
  }

  private int count(UUID id) {
    Integer total =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM pantry_items WHERE id=:id", Map.of("id", id), Integer.class);
    return total == null ? 0 : total;
  }

  private Map<String, Object> pulled(UUID id) throws Exception {
    var pull = post("/api/sync/pull", "{\"lastPulledAt\":null}");
    List<Map<String, Object>> created =
        JsonPath.read(pull.body(), "$.data.changes.pantry_items.created");
    return created.stream()
        .filter(r -> id.toString().equals(r.get("id")))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Producto no devuelto por el pull: " + id));
  }

  private String item(UUID id, String name, String note, String status, UUID forgedAddedBy) {
    return build(id, name, note, status, forgedAddedBy, "\"quantity\":2");
  }

  private String itemWith(UUID id, String extraFields) {
    return build(id, "Pan", null, "PENDING", null, extraFields);
  }

  private String build(
      UUID id, String name, String note, String status, UUID forgedAddedBy, String extraFields) {
    String noteJson = note == null ? "null" : "\"" + note + "\"";
    String forged = forgedAddedBy == null ? "" : ",\"added_by\":\"" + forgedAddedBy + "\"";
    String extra = extraFields.isEmpty() ? "" : "," + extraFields;
    return "{\"id\":\""
        + id
        + "\",\"elderly_id\":\""
        + elderly
        + "\",\"name\":\""
        + name
        + "\",\"note\":"
        + noteJson
        + ",\"status\":\""
        + status
        + "\""
        + forged
        + extra
        + "}";
  }

  private String withUpdatedAt(String record, long millis) {
    return record.substring(0, record.length() - 1) + ",\"updated_at\":" + millis + "}";
  }

  private HttpResponse<String> push(String operation, String records) throws Exception {
    return post(
        "/api/sync/push",
        "{\"lastPulledAt\":"
            + pullTimestamp()
            + ",\"changes\":{\"pantry_items\":{\""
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
