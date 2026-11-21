package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import com.oreodoble.easycare_backend.repository.MedicationLogRepository;
import com.oreodoble.easycare_backend.repository.MedicationRepository;
import com.oreodoble.easycare_backend.repository.PrescriptionRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import com.oreodoble.easycare_backend.security.JwtService;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.CareMembershipService;
import com.oreodoble.easycare_backend.service.DoseScheduleCalculator;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
class SyncElderlyMedicationLogsIntegrationTest {

  @Value("${local.server.port}")
  private int port;

  @Autowired private UserRepository users;
  @Autowired private ElderlyRepository elderlies;
  @Autowired private MedicationRepository medications;
  @Autowired private PrescriptionRepository prescriptions;
  @Autowired private MedicationLogRepository medicationLogs;
  @Autowired private JwtService jwt;
  @Autowired private CareMembershipService careMembershipService;
  @Autowired private NamedParameterJdbcTemplate jdbc;

  private final List<UUID> userIds = new ArrayList<>();
  private final List<UUID> elderlyIds = new ArrayList<>();
  private final List<UUID> medicationIds = new ArrayList<>();
  private final List<UUID> prescriptionIds = new ArrayList<>();
  private final List<UUID> logIds = new ArrayList<>();

  private UUID elderlyId;
  private UUID caregiverId;
  private UUID elderlyUserId;
  private UUID prescriptionId;
  private String elderlyToken;
  private String caregiverToken;
  private LocalDateTime scheduledMadrid;
  private long scheduledEpochMs;
  private long administeredEpochMs;

  @BeforeEach
  void setUp() {
    User coordinator = user(Role.FAMILY_COORDINATOR);
    User caregiver = user(Role.CAREGIVER);
    User elderlyUser = user(Role.ELDERLY);
    caregiverId = caregiver.getId();
    elderlyUserId = elderlyUser.getId();
    Elderly elderly =
        elderlies.save(
            Elderly.builder()
                .firstName("Med")
                .lastName("Logs")
                .familyCoordinator(coordinator)
                .build());
    elderlyId = elderly.getId();
    elderlyIds.add(elderlyId);
    careMembershipService.upsertMembership(
        elderlyId, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    careMembershipService.upsertMembership(
        elderlyId, elderlyUserId, MembershipStatus.ACTIVE, Set.of(Role.ELDERLY));

    Medication medication =
        medications.save(
            Medication.builder()
                .elderly(elderly)
                .name("Paracetamol")
                .activeIngredient("Paracetamol")
                .format(MedicationFormat.PILL)
                .build());
    medicationIds.add(medication.getId());

    LocalDate start = LocalDate.of(2026, 11, 1);
    Prescription prescription =
        prescriptions.save(
            Prescription.builder()
                .elderly(elderly)
                .medication(medication)
                .doseAmount(new BigDecimal("1.000"))
                .doseUnit("comp")
                .frequencyHours(24)
                .intakeTime(LocalTime.of(9, 0))
                .startDate(start)
                .build());
    prescriptionId = prescription.getId();
    prescriptionIds.add(prescriptionId);

    scheduledMadrid =
        DoseScheduleCalculator.scheduledTimesOn(
                LocalTime.of(9, 0), 24, start, null, LocalDate.of(2026, 11, 18))
            .getFirst();
    scheduledEpochMs =
        scheduledMadrid.atZone(DoseScheduleCalculator.ZONE).toInstant().toEpochMilli();
    administeredEpochMs = scheduledEpochMs + 60_000L;

    elderlyToken = jwt.generateToken(new UserPrincipal(elderlyUser));
    caregiverToken = jwt.generateToken(new UserPrincipal(caregiver));
  }

  @AfterEach
  void cleanUp() {
    var params =
        Map.of(
            "logs",
            logIds.isEmpty() ? List.of(UUID.randomUUID()) : logIds,
            "prescriptions",
            prescriptionIds.isEmpty() ? List.of(UUID.randomUUID()) : prescriptionIds,
            "medications",
            medicationIds.isEmpty() ? List.of(UUID.randomUUID()) : medicationIds,
            "ids",
            elderlyIds.isEmpty() ? List.of(UUID.randomUUID()) : elderlyIds,
            "users",
            userIds.isEmpty() ? List.of(UUID.randomUUID()) : userIds);
    jdbc.update("DELETE FROM medication_logs WHERE id IN (:logs)", params);
    jdbc.update("DELETE FROM medication_logs WHERE prescription_id IN (:prescriptions)", params);
    jdbc.update("DELETE FROM prescriptions WHERE id IN (:prescriptions)", params);
    jdbc.update("DELETE FROM medications WHERE id IN (:medications)", params);
    jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM caregiver_assignments WHERE elderly_id IN (:ids)", params);
    jdbc.update("DELETE FROM elderlies WHERE id IN (:ids)", params);
    jdbc.update("DELETE FROM users WHERE id IN (:users)", params);
  }

  @Test
  void elderlyThenCaregiverSameDeterministicIdReturnsCanonicalWithoutRewrite() throws Exception {
    UUID sharedId = UUID.randomUUID();
    logIds.add(sharedId);
    long elderlyCursor = pullTimestamp(elderlyToken);
    assertThat(
            push(
                    elderlyToken,
                    dose(
                        sharedId,
                        prescriptionId,
                        elderlyUserId,
                        scheduledEpochMs,
                        administeredEpochMs),
                    elderlyCursor)
                .statusCode())
        .isEqualTo(200);

    long caregiverCursor = pullTimestamp(caregiverToken);
    var conflict =
        push(
            caregiverToken,
            dose(
                sharedId,
                prescriptionId,
                caregiverId,
                scheduledEpochMs,
                administeredEpochMs + 5_000L),
            caregiverCursor);
    assertThat(conflict.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<String>read(conflict.body(), "$.data.conflicts[0].reason"))
        .isEqualTo("DOSE_ALREADY_RECORDED");
    assertThat(JsonPath.<String>read(conflict.body(), "$.data.conflicts[0].canonical.caregiver_id"))
        .isEqualTo(elderlyUserId.toString());
    assertThat(medicationLogs.findById(sharedId).orElseThrow().getCaregiver().getId())
        .isEqualTo(elderlyUserId);
  }

  @Test
  void caregiverThenElderlySameDeterministicIdPreservesCaregiver() throws Exception {
    UUID sharedId = UUID.randomUUID();
    logIds.add(sharedId);
    long caregiverCursor = pullTimestamp(caregiverToken);
    assertThat(
            push(
                    caregiverToken,
                    dose(
                        sharedId,
                        prescriptionId,
                        caregiverId,
                        scheduledEpochMs,
                        administeredEpochMs),
                    caregiverCursor)
                .statusCode())
        .isEqualTo(200);

    long elderlyCursor = pullTimestamp(elderlyToken);
    var conflict =
        push(
            elderlyToken,
            dose(
                sharedId,
                prescriptionId,
                elderlyUserId,
                scheduledEpochMs,
                administeredEpochMs + 1_000L),
            elderlyCursor);
    assertThat(conflict.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<String>read(conflict.body(), "$.data.conflicts[0].reason"))
        .isEqualTo("DOSE_ALREADY_RECORDED");
    assertThat(JsonPath.<String>read(conflict.body(), "$.data.conflicts[0].canonical.caregiver_id"))
        .isEqualTo(caregiverId.toString());
    Map<String, Object> canonical = JsonPath.read(conflict.body(), "$.data.conflicts[0].canonical");
    assertThat(canonical).doesNotContainKey("exception_reason");
    assertThat(medicationLogs.findById(sharedId).orElseThrow().getCaregiver().getId())
        .isEqualTo(caregiverId);
  }

  @Test
  void lostResponseReplayIsNoopAndConsecutiveHourlySlotsRemainDistinct() throws Exception {
    UUID logId = UUID.randomUUID();
    logIds.add(logId);
    long cursor = pullTimestamp(elderlyToken);
    String payload =
        dose(logId, prescriptionId, elderlyUserId, scheduledEpochMs, administeredEpochMs);
    assertThat(push(elderlyToken, payload, cursor).statusCode()).isEqualTo(200);
    assertThat(push(elderlyToken, payload, cursor).statusCode()).isEqualTo(200);
    LocalDateTime original = medicationLogs.findById(logId).orElseThrow().getAdministeredAt();

    // Hourly prescription: two consecutive winter slots are distinct keys.
    LocalDate start = LocalDate.of(2026, 1, 10);
    Prescription hourly =
        prescriptions.save(
            Prescription.builder()
                .elderly(elderlies.findById(elderlyId).orElseThrow())
                .medication(medications.findById(medicationIds.getFirst()).orElseThrow())
                .doseAmount(BigDecimal.ONE)
                .doseUnit("comp")
                .frequencyHours(1)
                .intakeTime(LocalTime.of(8, 0))
                .startDate(start)
                .build());
    prescriptionIds.add(hourly.getId());
    List<LocalDateTime> slots =
        DoseScheduleCalculator.scheduledTimesOn(LocalTime.of(8, 0), 1, start, null, start);
    assertThat(slots.size()).isGreaterThanOrEqualTo(2);
    long slot0 = slots.get(0).atZone(DoseScheduleCalculator.ZONE).toInstant().toEpochMilli();
    long slot1 = slots.get(1).atZone(DoseScheduleCalculator.ZONE).toInstant().toEpochMilli();
    UUID id0 = UUID.randomUUID();
    UUID id1 = UUID.randomUUID();
    logIds.add(id0);
    logIds.add(id1);
    long hourlyCursor = pullTimestamp(caregiverToken);
    assertThat(
            push(
                    caregiverToken,
                    dose(id0, hourly.getId(), caregiverId, slot0, slot0 + 1000),
                    hourlyCursor)
                .statusCode())
        .isEqualTo(200);
    assertThat(
            push(
                    caregiverToken,
                    dose(id1, hourly.getId(), caregiverId, slot1, slot1 + 1000),
                    hourlyCursor)
                .statusCode())
        .isEqualTo(200);
    assertThat(medicationLogs.findById(id0)).isPresent();
    assertThat(medicationLogs.findById(id1)).isPresent();
    assertThat(medicationLogs.findById(logId).orElseThrow().getAdministeredAt())
        .isEqualTo(original);
  }

  @Test
  void legacyDifferentIdCollisionAndDuplicateSlotInBatchRejected() throws Exception {
    UUID first = UUID.randomUUID();
    UUID legacy = UUID.randomUUID();
    logIds.add(first);
    logIds.add(legacy);
    long cursor = pullTimestamp(caregiverToken);
    assertThat(
            push(
                    caregiverToken,
                    dose(first, prescriptionId, caregiverId, scheduledEpochMs, administeredEpochMs),
                    cursor)
                .statusCode())
        .isEqualTo(200);

    var conflict =
        push(
            elderlyToken,
            dose(
                legacy,
                prescriptionId,
                elderlyUserId,
                scheduledEpochMs,
                administeredEpochMs + 2000),
            pullTimestamp(elderlyToken));
    assertThat(conflict.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<String>read(conflict.body(), "$.data.conflicts[0].canonical.id"))
        .isEqualTo(first.toString());

    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    logIds.add(a);
    logIds.add(b);
    String batch =
        "{\"lastPulledAt\":"
            + pullTimestamp(caregiverToken)
            + ",\"changes\":{\"medication_logs\":{\"created\":["
            + dose(
                a,
                prescriptionId,
                caregiverId,
                scheduledEpochMs + 86_400_000L,
                scheduledEpochMs + 86_401_000L)
            + ","
            + dose(
                b,
                prescriptionId,
                caregiverId,
                scheduledEpochMs + 86_400_000L,
                scheduledEpochMs + 86_402_000L)
            + "]}}}";
    assertThat(post(caregiverToken, "/api/sync/push", batch).statusCode()).isEqualTo(400);
  }

  @Test
  void prescriptionRescheduleDoesNotHideCanonicalThenNewSlotIsNoLongerScheduled() throws Exception {
    UUID logId = UUID.randomUUID();
    logIds.add(logId);
    assertThat(
            push(
                    elderlyToken,
                    dose(
                        logId,
                        prescriptionId,
                        elderlyUserId,
                        scheduledEpochMs,
                        administeredEpochMs),
                    pullTimestamp(elderlyToken))
                .statusCode())
        .isEqualTo(200);

    jdbc.update(
        "UPDATE prescriptions SET intake_time = '15:00:00', updated_at = CURRENT_TIMESTAMP WHERE id = :id",
        Map.of("id", prescriptionId));

    // Replay / collision still sees the canonical row before schedule checks.
    var replay =
        push(
            elderlyToken,
            dose(logId, prescriptionId, elderlyUserId, scheduledEpochMs, administeredEpochMs),
            pullTimestamp(elderlyToken));
    assertThat(replay.statusCode()).isEqualTo(200);

    UUID newId = UUID.randomUUID();
    logIds.add(newId);
    var noLonger =
        push(
            elderlyToken,
            dose(newId, prescriptionId, elderlyUserId, scheduledEpochMs, administeredEpochMs),
            pullTimestamp(elderlyToken));
    assertThat(noLonger.statusCode()).isEqualTo(409);
    // Same slot already recorded → DOSE_ALREADY_RECORDED, not schedule rejection
    assertThat(JsonPath.<String>read(noLonger.body(), "$.data.conflicts[0].reason"))
        .isEqualTo("DOSE_ALREADY_RECORDED");

    long oldSlotWrongTime =
        LocalDateTime.of(2026, 11, 18, 9, 0)
            .atZone(DoseScheduleCalculator.ZONE)
            .toInstant()
            .toEpochMilli();
    // After reschedule to 15:00, a brand-new confirmation for 09:00 Madrid is no longer scheduled
    // only when that slot is free — use a free day still matching old intake.
    jdbc.update(
        "UPDATE prescriptions SET intake_time = '15:00:00', frequency_hours = 24, updated_at = CURRENT_TIMESTAMP WHERE id = :id",
        Map.of("id", prescriptionId));
    long unscheduled =
        LocalDateTime.of(2026, 11, 21, 9, 0)
            .atZone(DoseScheduleCalculator.ZONE)
            .toInstant()
            .toEpochMilli();
    UUID freeId = UUID.randomUUID();
    logIds.add(freeId);
    var terminal =
        push(
            elderlyToken,
            dose(freeId, prescriptionId, elderlyUserId, unscheduled, unscheduled + 1000),
            pullTimestamp(elderlyToken));
    assertThat(terminal.statusCode()).isEqualTo(409);
    assertThat(JsonPath.<String>read(terminal.body(), "$.data.conflicts[0].reason"))
        .isEqualTo("DOSE_NO_LONGER_SCHEDULED");
    assertThat(JsonPath.<Boolean>read(terminal.body(), "$.data.conflicts[0].deleted")).isTrue();
    assertThat(oldSlotWrongTime).isPositive();
  }

  @Test
  void operationalBatchCanCreatePrescriptionAndLogTogether() throws Exception {
    UUID newPrescription = UUID.randomUUID();
    UUID newLog = UUID.randomUUID();
    prescriptionIds.add(newPrescription);
    logIds.add(newLog);
    long slot =
        LocalDateTime.of(2026, 11, 22, 9, 0)
            .atZone(DoseScheduleCalculator.ZONE)
            .toInstant()
            .toEpochMilli();
    String body =
        "{\"lastPulledAt\":"
            + pullTimestamp(caregiverToken)
            + ",\"changes\":{"
            + "\"prescriptions\":{\"created\":[{"
            + "\"id\":\""
            + newPrescription
            + "\",\"elderly_id\":\""
            + elderlyId
            + "\",\"medication_id\":\""
            + medicationIds.getFirst()
            + "\",\"dose_amount\":1,\"dose_unit\":\"comp\",\"frequency_hours\":24,"
            + "\"intake_time\":\"09:00\",\"start_date\":\"2026-11-01\",\"end_date\":null,\"instructions\":null"
            + "}]},"
            + "\"medication_logs\":{\"created\":["
            + dose(newLog, newPrescription, caregiverId, slot, slot + 1000)
            + "]}}}";
    // Caregiver cannot create prescriptions (OWNER_ONLY) — use coordinator token.
    User coordinator =
        users.findAll().stream()
            .filter(u -> u.getRole() == Role.FAMILY_COORDINATOR && userIds.contains(u.getId()))
            .findFirst()
            .orElseThrow();
    String coordinatorToken = jwt.generateToken(new UserPrincipal(coordinator));
    body =
        "{\"lastPulledAt\":"
            + pullTimestamp(coordinatorToken)
            + ",\"changes\":{"
            + "\"prescriptions\":{\"created\":[{"
            + "\"id\":\""
            + newPrescription
            + "\",\"elderly_id\":\""
            + elderlyId
            + "\",\"medication_id\":\""
            + medicationIds.getFirst()
            + "\",\"dose_amount\":1,\"dose_unit\":\"comp\",\"frequency_hours\":24,"
            + "\"intake_time\":\"09:00\",\"start_date\":\"2026-11-01\",\"end_date\":null,\"instructions\":null"
            + "}]},"
            + "\"medication_logs\":{\"created\":["
            + dose(newLog, newPrescription, coordinator.getId(), slot, slot + 1000)
            + "]}}}";
    assertThat(post(coordinatorToken, "/api/sync/push", body).statusCode()).isEqualTo(200);
    assertThat(medicationLogs.findById(newLog)).isPresent();
  }

  private String dose(
      UUID id, UUID prescription, UUID caregiver, long scheduledMs, long administeredMs) {
    return "{\"id\":\""
        + id
        + "\",\"prescription_id\":\""
        + prescription
        + "\",\"caregiver_id\":\""
        + caregiver
        + "\",\"scheduled_time\":"
        + scheduledMs
        + ",\"administered_at\":"
        + administeredMs
        + ",\"status\":\"ADMINISTERED\",\"exception_reason\":null}";
  }

  private User user(Role role) {
    User user =
        users.save(
            User.builder()
                .firstName("Dose")
                .lastName("Test")
                .email(UUID.randomUUID() + "@dose.test")
                .passwordHash("no-login")
                .role(role)
                .onboardingComplete(true)
                .build());
    userIds.add(user.getId());
    return user;
  }

  private HttpResponse<String> push(String token, String record, long cursor) throws Exception {
    return post(
        token,
        "/api/sync/push",
        "{\"lastPulledAt\":"
            + cursor
            + ",\"changes\":{\"medication_logs\":{\"created\":["
            + record
            + "]}}}");
  }

  private long pullTimestamp(String token) throws Exception {
    return ((Number) JsonPath.read(post(token, "/api/sync/pull", "{}").body(), "$.data.timestamp"))
        .longValue();
  }

  private HttpResponse<String> post(String token, String path, String body) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
  }
}
