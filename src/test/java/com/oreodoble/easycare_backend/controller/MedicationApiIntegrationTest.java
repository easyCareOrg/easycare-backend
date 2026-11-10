package com.oreodoble.easycare_backend.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.oreodoble.easycare_backend.model.CaregiverAssignment;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import com.oreodoble.easycare_backend.security.JwtService;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.CareMembershipService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

// Servidor real y PostgreSQL real: la idempotencia concurrente depende de transacciones y bloqueos
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MedicationApiIntegrationTest {

  private static final HttpClient HTTP =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
  private static final int CONCURRENT_RETRIES = 6;

  @Value("${local.server.port}")
  private int port;

  @Autowired private UserRepository userRepository;
  @Autowired private ElderlyRepository elderlyRepository;
  @Autowired private CaregiverAssignmentRepository assignmentRepository;
  @Autowired private CareMembershipService careMembershipService;
  @Autowired private JwtService jwtService;
  @Autowired private DataSource dataSource;

  private NamedParameterJdbcTemplate jdbc;
  private final List<UUID> userIds = new ArrayList<>();
  private final List<UUID> elderlyIds = new ArrayList<>();

  private Elderly elderly;
  private Elderly otherElderly;
  private User caregiver;
  private String coordinatorToken;
  private String otherCoordinatorToken;
  private String caregiverToken;

  @BeforeEach
  void setUp() {
    jdbc = new NamedParameterJdbcTemplate(dataSource);

    User coordinator = createUser(Role.FAMILY_COORDINATOR);
    User otherCoordinator = createUser(Role.FAMILY_COORDINATOR);
    caregiver = createUser(Role.CAREGIVER);
    elderly = createElderly(coordinator);
    otherElderly = createElderly(otherCoordinator);
    assignmentRepository.save(
        CaregiverAssignment.builder()
            .elderly(elderly)
            .caregiver(caregiver)
            .status(AssignmentStatus.ACTIVE)
            .build());

    coordinatorToken = jwtService.generateToken(new UserPrincipal(coordinator));
    otherCoordinatorToken = jwtService.generateToken(new UserPrincipal(otherCoordinator));
    caregiverToken = jwtService.generateToken(new UserPrincipal(caregiver));
  }

  // Borrado físico: el borrado lógico de las entidades dejaría datos de prueba en
  // la BD
  @AfterEach
  void cleanUp() {
    Map<String, Object> ids = Map.of("elderlies", elderlyIds, "users", userIds);
    jdbc.update("DELETE FROM prescriptions WHERE elderly_id IN (:elderlies)", ids);
    jdbc.update("DELETE FROM medications WHERE elderly_id IN (:elderlies)", ids);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:elderlies)", ids);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:elderlies)", ids);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:elderlies)", ids);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", ids);
  }

  @Test
  void creaMedicamentoYUnReenvioDevuelveElMismoSinDuplicar() throws Exception {
    UUID id = UUID.randomUUID();

    HttpResponse<String> first = post(coordinatorToken, medicationsOf(elderly), medication(id));
    HttpResponse<String> retry = post(coordinatorToken, medicationsOf(elderly), medication(id));

    assertThat(first.statusCode()).isEqualTo(201);
    assertThat(retry.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<String>read(retry.body(), "$.data.id")).isEqualTo(id.toString());
    assertThat(countById("medications", id)).isEqualTo(1);
  }

  @Test
  void reenviosSimultaneosDeUnMedicamentoCreanUnSoloRegistro() throws Exception {
    UUID id = UUID.randomUUID();

    List<Integer> statuses =
        postConcurrently(coordinatorToken, medicationsOf(elderly), medication(id));

    assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
    assertThat(statuses).filteredOn(s -> s == 200).hasSize(CONCURRENT_RETRIES - 1);
    assertThat(countById("medications", id)).isEqualTo(1);
  }

  @Test
  void idDeMedicamentoUsadoPorOtraFamiliaRespondeConflict() throws Exception {
    UUID id = UUID.randomUUID();
    post(coordinatorToken, medicationsOf(elderly), medication(id));

    HttpResponse<String> response =
        post(otherCoordinatorToken, medicationsOf(otherElderly), medication(id));

    assertThat(response.statusCode()).isEqualTo(409);
  }

  @Test
  void responsableDeOtraFamiliaNoVeNiCreaMedicacion() throws Exception {
    assertThat(get(otherCoordinatorToken, medicationsOf(elderly)).statusCode()).isEqualTo(404);
    assertThat(get(otherCoordinatorToken, prescriptionsOf(elderly)).statusCode()).isEqualTo(404);
    assertThat(
            post(otherCoordinatorToken, medicationsOf(elderly), medication(UUID.randomUUID()))
                .statusCode())
        .isEqualTo(404);
  }

  @Test
  void cuidadorNoPuedeCrearMedicamentos() throws Exception {
    HttpResponse<String> response =
        post(caregiverToken, medicationsOf(elderly), medication(UUID.randomUUID()));

    assertThat(response.statusCode()).isEqualTo(403);
  }

  @Test
  void cuidadorConMembresiaDeCoordinadorPuedeCrearMedicamentosYListarElAnciano() throws Exception {
    careMembershipService.upsertMembership(
        elderly.getId(),
        caregiver.getId(),
        Set.of(Role.CAREGIVER, Role.FAMILY_COORDINATOR),
        MembershipStatus.ACTIVE);

    UUID medicationId = UUID.randomUUID();
    HttpResponse<String> created =
        post(caregiverToken, medicationsOf(elderly), medication(medicationId));
    HttpResponse<String> elderliesResponse = get(caregiverToken, "/api/elderlies");

    assertThat(created.statusCode()).isEqualTo(201);
    assertThat(elderliesResponse.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<List<String>>read(elderliesResponse.body(), "$.data[*].id"))
        .containsExactly(elderly.getId().toString());
  }

  @Test
  void sinTokenRespondeUnauthorized() throws Exception {
    assertThat(get(null, medicationsOf(elderly)).statusCode()).isEqualTo(401);
  }

  @Test
  void medicamentoConNombreEnBlancoRespondeBadRequest() throws Exception {
    UUID id = UUID.randomUUID();
    String body =
        """
        {"id": "%s", "name": "   ", "format": "PILL"}
        """
            .formatted(id);

    assertThat(post(coordinatorToken, medicationsOf(elderly), body).statusCode()).isEqualTo(400);
    assertThat(countById("medications", id)).isZero();
  }

  @Test
  void creaPautaYLaListaConSusInstrucciones() throws Exception {
    UUID medicationId = createMedication();
    UUID id = UUID.randomUUID();

    HttpResponse<String> first =
        post(
            coordinatorToken,
            prescriptionsOf(elderly),
            prescription(id, medicationId, "1.5", "\"2026-12-31\"", "\"Tomar con comida\""));
    HttpResponse<String> retry =
        post(
            coordinatorToken,
            prescriptionsOf(elderly),
            prescription(id, medicationId, "1.5", "\"2026-12-31\"", "\"Tomar con comida\""));
    String list = get(coordinatorToken, prescriptionsOf(elderly)).body();

    assertThat(first.statusCode()).isEqualTo(201);
    assertThat(retry.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<List<String>>read(list, "$.data[*].id")).containsExactly(id.toString());
    assertThat(JsonPath.<String>read(list, "$.data[0].medicationName")).isEqualTo("Paracetamol");
    assertThat(JsonPath.<String>read(list, "$.data[0].medicationFormat")).isEqualTo("PILL");
    assertThat(JsonPath.<String>read(list, "$.data[0].instructions")).isEqualTo("Tomar con comida");
    assertThat(JsonPath.<String>read(list, "$.data[0].endDate")).isEqualTo("2026-12-31");
  }

  @Test
  void creaPautaSinInstruccionesNiFechaDeFin() throws Exception {
    UUID id = UUID.randomUUID();

    HttpResponse<String> response =
        post(
            coordinatorToken,
            prescriptionsOf(elderly),
            prescription(id, createMedication(), "500", "null", "null"));

    Map<String, Object> data = JsonPath.read(response.body(), "$.data");
    assertThat(response.statusCode()).isEqualTo(201);
    assertThat(data.get("instructions")).isNull();
    assertThat(data.get("endDate")).isNull();
  }

  @Test
  void reenviosSimultaneosDeUnaPautaCreanUnSoloRegistro() throws Exception {
    UUID id = UUID.randomUUID();
    String body = prescription(id, createMedication(), "1", "null", "null");

    List<Integer> statuses = postConcurrently(coordinatorToken, prescriptionsOf(elderly), body);

    assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
    assertThat(statuses).filteredOn(s -> s == 200).hasSize(CONCURRENT_RETRIES - 1);
    assertThat(countById("prescriptions", id)).isEqualTo(1);
  }

  @Test
  void pautaConMedicamentoDeOtroAncianoRespondeNotFound() throws Exception {
    UUID foreignMedicationId = UUID.randomUUID();
    post(otherCoordinatorToken, medicationsOf(otherElderly), medication(foreignMedicationId));
    UUID id = UUID.randomUUID();

    HttpResponse<String> response =
        post(
            coordinatorToken,
            prescriptionsOf(elderly),
            prescription(id, foreignMedicationId, "1", "null", "null"));

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(countById("prescriptions", id)).isZero();
  }

  @Test
  void pautaConDatosInvalidosRespondeBadRequestSinGuardar() throws Exception {
    UUID medicationId = createMedication();
    UUID zeroDose = UUID.randomUUID();
    UUID endBeforeStart = UUID.randomUUID();

    HttpResponse<String> zeroDoseResponse =
        post(
            coordinatorToken,
            prescriptionsOf(elderly),
            prescription(zeroDose, medicationId, "0", "null", "null"));
    HttpResponse<String> endBeforeStartResponse =
        post(
            coordinatorToken,
            prescriptionsOf(elderly),
            prescription(endBeforeStart, medicationId, "1", "\"2026-01-01\"", "null"));

    assertThat(zeroDoseResponse.statusCode()).isEqualTo(400);
    assertThat(JsonPath.<Map<String, String>>read(zeroDoseResponse.body(), "$.data"))
        .containsKey("doseAmount");
    assertThat(endBeforeStartResponse.statusCode()).isEqualTo(400);
    assertThat(countById("prescriptions", zeroDose)).isZero();
    assertThat(countById("prescriptions", endBeforeStart)).isZero();
  }

  @Test
  void editaUnaPautaYConservaElIdentificador() throws Exception {
    UUID medicationId = createMedication();
    UUID id = UUID.randomUUID();
    post(
        coordinatorToken,
        prescriptionsOf(elderly),
        prescription(id, medicationId, "1", "null", "\"Tomar con comida\""));

    HttpResponse<String> response =
        put(
            coordinatorToken,
            prescriptionsOf(elderly) + "/" + id,
            updateBody(medicationId, "2.5", "null"));
    String list = get(coordinatorToken, prescriptionsOf(elderly)).body();

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(JsonPath.<List<String>>read(list, "$.data[*].id")).containsExactly(id.toString());
    assertThat(JsonPath.<Double>read(list, "$.data[0].doseAmount")).isEqualTo(2.5);
    assertThat(JsonPath.<String>read(list, "$.data[0].instructions")).isNull();
  }

  @Test
  void editarPautaConDatosInvalidosRespondeBadRequestSinCambiarla() throws Exception {
    UUID medicationId = createMedication();
    UUID id = UUID.randomUUID();
    post(
        coordinatorToken,
        prescriptionsOf(elderly),
        prescription(id, medicationId, "1", "null", "null"));

    HttpResponse<String> response =
        put(
            coordinatorToken,
            prescriptionsOf(elderly) + "/" + id,
            updateBody(medicationId, "0", "null"));
    String list = get(coordinatorToken, prescriptionsOf(elderly)).body();

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(JsonPath.<Double>read(list, "$.data[0].doseAmount")).isEqualTo(1.0);
  }

  @Test
  void eliminarPautaEsBorradoLogicoQueActualizaUpdatedAtParaLaSincronizacion() throws Exception {
    UUID id = UUID.randomUUID();
    post(
        coordinatorToken,
        prescriptionsOf(elderly),
        prescription(id, createMedication(), "1", "null", "null"));
    Map<String, Object> idParam = Map.of("id", id);
    jdbc.update(
        "UPDATE prescriptions SET updated_at = updated_at - interval '1 hour' WHERE id = :id",
        idParam);
    LocalDateTime updatedBefore = updatedAtOf(id);

    HttpResponse<String> response = delete(coordinatorToken, prescriptionsOf(elderly) + "/" + id);
    String list = get(coordinatorToken, prescriptionsOf(elderly)).body();

    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(JsonPath.<List<String>>read(list, "$.data")).isEmpty();
    assertThat(countById("prescriptions", id)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT deleted_at IS NOT NULL FROM prescriptions WHERE id = :id",
                idParam,
                Boolean.class))
        .isTrue();
    assertThat(updatedAtOf(id)).isAfter(updatedBefore);
    assertThat(delete(coordinatorToken, prescriptionsOf(elderly) + "/" + id).statusCode())
        .isEqualTo(404);
  }

  @Test
  void editarOEliminarPautaDeOtraFamiliaOComoCuidadorEstaProhibido() throws Exception {
    UUID medicationId = createMedication();
    UUID id = UUID.randomUUID();
    post(
        coordinatorToken,
        prescriptionsOf(elderly),
        prescription(id, medicationId, "1", "null", "null"));
    String path = prescriptionsOf(elderly) + "/" + id;
    String body = updateBody(medicationId, "9", "null");

    assertThat(put(otherCoordinatorToken, path, body).statusCode()).isEqualTo(404);
    assertThat(delete(otherCoordinatorToken, path).statusCode()).isEqualTo(404);
    assertThat(put(caregiverToken, path, body).statusCode()).isEqualTo(403);
    assertThat(delete(caregiverToken, path).statusCode()).isEqualTo(403);
    assertThat(
            JsonPath.<List<String>>read(
                get(coordinatorToken, prescriptionsOf(elderly)).body(), "$.data[*].id"))
        .containsExactly(id.toString());
  }

  @Test
  void listaSoloLosAncianosDelResponsable() throws Exception {
    String list = get(coordinatorToken, "/api/elderlies").body();

    assertThat(JsonPath.<List<String>>read(list, "$.data[*].id"))
        .containsExactly(elderly.getId().toString());
    assertThat(get(caregiverToken, "/api/elderlies").statusCode()).isEqualTo(403);
  }

  private User createUser(Role role) {
    User user =
        userRepository.save(
            User.builder()
                .firstName("Test")
                .lastName("EasyCare")
                .email(UUID.randomUUID() + "@test.easycare.local")
                .passwordHash("no-login")
                .role(role)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private Elderly createElderly(User coordinator) {
    Elderly saved =
        elderlyRepository.save(
            Elderly.builder()
                .familyCoordinator(coordinator)
                .firstName("Test")
                .lastName("EasyCare")
                .build());
    elderlyIds.add(saved.getId());
    return saved;
  }

  private UUID createMedication() throws Exception {
    UUID id = UUID.randomUUID();
    assertThat(post(coordinatorToken, medicationsOf(elderly), medication(id)).statusCode())
        .isEqualTo(201);
    return id;
  }

  private static String medicationsOf(Elderly elderly) {
    return "/api/elderlies/" + elderly.getId() + "/medications";
  }

  private static String prescriptionsOf(Elderly elderly) {
    return "/api/elderlies/" + elderly.getId() + "/prescriptions";
  }

  private static String medication(UUID id) {
    return """
        {"id": "%s", "name": "Paracetamol", "activeIngredient": "Paracetamol", "format": "PILL"}
        """
        .formatted(id);
  }

  // endDate e instructions se pasan ya como literal JSON (null o "texto")
  private static String prescription(
      UUID id, UUID medicationId, String doseAmount, String endDate, String instructions) {
    return """
        {"id": "%s", "medicationId": "%s", "doseAmount": %s, "doseUnit": "mg",
         "frequencyHours": 8, "intakeTime": "08:00", "startDate": "2026-10-16",
         "endDate": %s, "instructions": %s}
        """
        .formatted(id, medicationId, doseAmount, endDate, instructions);
  }

  private static String updateBody(UUID medicationId, String doseAmount, String instructions) {
    return """
        {"medicationId": "%s", "doseAmount": %s, "doseUnit": "mg", "frequencyHours": 12,
         "intakeTime": "09:00", "startDate": "2026-10-16", "endDate": null,
         "instructions": %s}
        """
        .formatted(medicationId, doseAmount, instructions);
  }

  private LocalDateTime updatedAtOf(UUID prescriptionId) {
    return jdbc.queryForObject(
        "SELECT updated_at FROM prescriptions WHERE id = :id",
        Map.of("id", prescriptionId),
        LocalDateTime.class);
  }

  private int countById(String table, UUID id) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM " + table + " WHERE id = :id", Map.of("id", id), Integer.class);
  }

  private HttpResponse<String> get(String token, String path) throws Exception {
    return HTTP.send(request(token, path).GET().build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String token, String path, String json) throws Exception {
    return HTTP.send(
        request(token, path)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> put(String token, String path, String json) throws Exception {
    return HTTP.send(
        request(token, path)
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(json))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> delete(String token, String path) throws Exception {
    return HTTP.send(request(token, path).DELETE().build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest.Builder request(String token, String path) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    if (token != null) {
      builder.header("Authorization", "Bearer " + token);
    }
    return builder;
  }

  private List<Integer> postConcurrently(String token, String path, String json) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Integer>> futures = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT_RETRIES)) {
      for (int i = 0; i < CONCURRENT_RETRIES; i++) {
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  return post(token, path, json).statusCode();
                }));
      }
      start.countDown();
      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> future : futures) {
        statuses.add(future.get(30, TimeUnit.SECONDS));
      }
      return statuses;
    }
  }
}
