package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.enums.AttachmentEntryType;
import com.oreodoble.easycare_backend.model.enums.MedicationLogStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.model.enums.TimeEntryStatus;
import com.oreodoble.easycare_backend.model.enums.VitalSignType;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.LogbookAttachmentService;
import com.oreodoble.easycare_backend.sync.dto.PushRequest;
import com.oreodoble.easycare_backend.sync.dto.TableChanges;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Validates the entire batch before any write, using the same transaction as SyncService. */
@Component
@RequiredArgsConstructor
public class SyncPushGuard {
  private static final Set<String> WRITABLE =
      Set.of(
          "care_memberships",
          "care_shifts",
          "time_entries",
          "visits",
          "pantry_items",
          "medications",
          "prescriptions",
          "routines",
          "daily_tasks",
          "medication_logs",
          "incidents",
          "custom_vital_types",
          "vital_signs",
          "logbook_attachments",
          "handover_audios",
          "handover_extractions",
          "prescription_scans",
          "prescription_scan_items",
          "log_entries",
          "family_messages",
          "family_message_reads");
  private static final Set<String> READ_ONLY =
      Set.of("users", "elderlies", "caregiver_assignments", "care_alerts");
  private static final Set<String> OWNER_ONLY =
      Set.of(
          "care_memberships",
          "care_shifts",
          "visits",
          "medications",
          "prescriptions",
          "routines",
          "prescription_scans",
          "prescription_scan_items");
  private static final Set<String> ELDERLY_WRITABLE = Set.of("medication_logs");
  private final NamedParameterJdbcTemplate jdbc;

  /**
   * @return ids of medication_logs that are identical replays and must not be mutated on apply
   */
  public Set<String> validate(UserPrincipal principal, PushRequest request) {
    long dbNow = SyncClocks.currentEpochMillis(jdbc);
    if (request.getLastPulledAt() == null
        || request.getLastPulledAt() < 0
        || request.getLastPulledAt() > dbNow + 1000) {
      throw badRequest("lastPulledAt debe proceder de un pull válido.");
    }
    jdbc.getJdbcTemplate().execute("SELECT pg_advisory_xact_lock(852)");
    Map<String, Map<String, Map<String, Object>>> pending = new HashMap<>();
    for (var entry : request.getChanges().entrySet()) {
      String table = entry.getKey();
      if (!WRITABLE.contains(table) && !READ_ONLY.contains(table))
        throw badRequest("Tabla no válida.");
      TableChanges changes = entry.getValue();
      if (changes == null) throw badRequest("Cambios de tabla no válidos.");
      List<Map<String, Object>> records = new ArrayList<>();
      if (changes.getCreated() != null) records.addAll(changes.getCreated());
      if (changes.getUpdated() != null) records.addAll(changes.getUpdated());
      boolean hasDeletes = changes.getDeleted() != null && !changes.getDeleted().isEmpty();
      if (READ_ONLY.contains(table) && (!records.isEmpty() || hasDeletes)) {
        throw new ResponseStatusException(
            HttpStatus.FORBIDDEN, "Esta tabla no admite escrituras por sync.");
      }
      Map<String, Map<String, Object>> index = new HashMap<>();
      for (var record : records) {
        if (record == null) throw badRequest("Registro no válido.");
        String id = uuid(record.get("id")).toString();
        if (index.put(id, record) != null) throw badRequest("Id duplicado en el lote.");
      }
      pending.put(table, index);
    }
    rejectDuplicateMedicationLogSlotsInBatch(pending);
    rejectDuplicateCustomVitalTypesInBatch(pending);

    Set<String> deletedMembershipIds = new HashSet<>();
    TableChanges membershipChanges = request.getChanges().get("care_memberships");
    if (membershipChanges != null && membershipChanges.getDeleted() != null) {
      for (String id : membershipChanges.getDeleted()) {
        deletedMembershipIds.add(uuid(id).toString());
      }
    }

    boolean elderlyAccount = principal.getRole() == Role.ELDERLY;
    List<SyncConflictException.Conflict> conflicts = new ArrayList<>();
    Set<String> noopIds = new HashSet<>();
    for (String table : pending.keySet().stream().sorted().toList()) {
      for (var entry :
          pending.get(table).entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
        Map<String, Object> existing = row(table, entry.getKey(), true);
        authorize(
            principal,
            table,
            entry.getValue(),
            existing,
            pending,
            deletedMembershipIds,
            false,
            elderlyAccount);
        if ("medication_logs".equals(table)) {
          handleMedicationLogConflicts(
              principal,
              elderlyAccount,
              entry.getKey(),
              entry.getValue(),
              existing,
              pending,
              request.getLastPulledAt(),
              conflicts,
              noopIds);
          continue;
        }
        if ("custom_vital_types".equals(table)) {
          handleCustomVitalTypeConflicts(
              entry.getKey(), entry.getValue(), existing, request.getLastPulledAt(), conflicts);
          continue;
        }
        if ("vital_signs".equals(table)
            && existing != null
            && existing.get("deleted_at") == null
            && CustomVitalFields.isIdenticalVitalSignReplay(entry.getValue(), existing)) {
          continue;
        }
        if ("time_entries".equals(table)
            && existing != null
            && existing.get("deleted_at") == null
            && TimeEntryFields.isIdenticalReplay(entry.getValue(), existing)) {
          noopIds.add(entry.getKey());
          continue;
        }
        conflict(table, entry.getKey(), existing, request.getLastPulledAt(), false, conflicts);
      }
      List<String> deleted = request.getChanges().get(table).getDeleted();
      if (deleted == null) continue;
      if ("time_entries".equals(table) && !deleted.isEmpty()) {
        throw badRequest("Los fichajes no se pueden eliminar.");
      }
      for (String id : deleted.stream().sorted().toList()) {
        uuid(id);
        if (pending.get(table).containsKey(id))
          throw badRequest("El mismo id se modifica y elimina.");
        Map<String, Object> existing = row(table, id, true);
        if (existing == null) continue;
        authorize(
            principal,
            table,
            existing,
            existing,
            pending,
            deletedMembershipIds,
            true,
            elderlyAccount);
        conflict(table, id, existing, request.getLastPulledAt(), true, conflicts);
      }
    }
    validateUniqueOpenTimeEntries(principal.getId(), pending, conflicts);
    if (!conflicts.isEmpty()) throw new SyncConflictException(conflicts);
    validateCareMembershipCoordinatorInvariants(request, pending);
    validateCareShiftPayloads(pending);
    validateTimeEntryPayloads(pending, dbNow);
    validateVisitPayloads(pending);
    validatePantryPayloads(pending);
    return Set.copyOf(noopIds);
  }

  private void rejectDuplicateMedicationLogSlotsInBatch(
      Map<String, Map<String, Map<String, Object>>> pending) {
    Map<String, Map<String, Object>> logs = pending.get("medication_logs");
    if (logs == null || logs.isEmpty()) {
      return;
    }
    Set<String> seen = new HashSet<>();
    for (var entry : logs.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      Map<String, Object> record = entry.getValue();
      UUID prescriptionId = uuid(record.get("prescription_id"));
      LocalDateTime scheduled = SyncTimestamps.parseDateTimeMillis(record.get("scheduled_time"));
      if (scheduled == null) {
        throw badRequest("scheduled_time de toma no válido.");
      }
      String key = MedicationLogSyncSupport.slotKey(prescriptionId, scheduled);
      if (!seen.add(key)) {
        throw badRequest(
            "El lote contiene dos confirmaciones distintas para la misma pauta y hora.");
      }
    }
  }

  private void handleMedicationLogConflicts(
      UserPrincipal principal,
      boolean elderlyAccount,
      String localId,
      Map<String, Object> record,
      Map<String, Object> existingById,
      Map<String, Map<String, Map<String, Object>>> pending,
      long since,
      List<SyncConflictException.Conflict> conflicts,
      Set<String> noopMedicationLogIds) {
    UUID prescriptionId = uuid(record.get("prescription_id"));
    LocalDateTime scheduled = SyncTimestamps.parseDateTimeMillis(record.get("scheduled_time"));
    Long scheduledEpoch = MedicationLogSyncSupport.epochMillis(record.get("scheduled_time"));
    Long administeredEpoch = MedicationLogSyncSupport.epochMillis(record.get("administered_at"));

    Map<String, Object> prescription =
        resolvePrescription(prescriptionId, pending, /* allowDeleted */ true);

    // 1) Existing by ID: never mutate. Identical replay → noop; same slot other content → 409;
    //    different slot → reject.
    if (existingById != null) {
      if (existingById.get("deleted_at") != null) {
        conflicts.add(new SyncConflictException.Conflict("medication_logs", localId, true));
        return;
      }
      if (!MedicationLogSyncSupport.sameSlotKey(record, existingById)) {
        throw badRequest("No se puede reutilizar un id de toma para otra pauta u hora.");
      }
      if (MedicationLogSyncSupport.isIdenticalReplay(record, existingById)) {
        noopMedicationLogIds.add(localId);
        return;
      }
      conflicts.add(doseAlreadyRecorded(localId, existingById, elderlyAccount));
      return;
    }

    // 2) Existing by exact (prescription_id, scheduled_time) — including legacy different IDs.
    Map<String, Object> bySlot = findMedicationLogByExactSlot(prescriptionId, scheduled);
    if (bySlot != null) {
      if (bySlot.get("deleted_at") != null) {
        conflicts.add(new SyncConflictException.Conflict("medication_logs", localId, true));
        return;
      }
      if (MedicationLogSyncSupport.isIdenticalReplay(record, bySlot)
          && uuid(bySlot.get("id")).toString().equals(localId)) {
        noopMedicationLogIds.add(localId);
        return;
      }
      conflicts.add(doseAlreadyRecorded(localId, bySlot, elderlyAccount));
      return;
    }

    // 3) New confirmation: elderly schedule check after canonical collision checks.
    if (elderlyAccount) {
      if (prescription == null || prescription.get("deleted_at") != null) {
        conflicts.add(
            new SyncConflictException.Conflict(
                "medication_logs",
                localId,
                true,
                null,
                MedicationLogSyncSupport.REASON_DOSE_NO_LONGER_SCHEDULED));
        return;
      }
      validateElderlyNewDoseShape(principal, record);
      LocalTime intake = toLocalTime(prescription.get("intake_time"));
      Integer frequency =
          prescription.get("frequency_hours") == null
              ? null
              : ((Number) prescription.get("frequency_hours")).intValue();
      LocalDate startDate = toLocalDate(prescription.get("start_date"));
      LocalDate endDate = toLocalDate(prescription.get("end_date"));
      boolean scheduledOk =
          MedicationLogSyncSupport.isScheduledDose(
              intake, frequency, startDate, endDate, scheduledEpoch);
      boolean dayOk =
          MedicationLogSyncSupport.confirmationDayMatchesSchedule(
              scheduledEpoch, administeredEpoch);
      if (!scheduledOk || !dayOk) {
        conflicts.add(
            new SyncConflictException.Conflict(
                "medication_logs",
                localId,
                true,
                null,
                MedicationLogSyncSupport.REASON_DOSE_NO_LONGER_SCHEDULED));
        return;
      }
    }

    // Standard lastPulledAt conflict only when an existing row was somehow missed above.
    if (existingById != null) {
      conflict("medication_logs", localId, existingById, since, false, conflicts);
    }
  }

  private SyncConflictException.Conflict doseAlreadyRecorded(
      String localId, Map<String, Object> canonicalRow, boolean elderlyAccount) {
    return new SyncConflictException.Conflict(
        "medication_logs",
        localId,
        false,
        MedicationLogSyncSupport.toPullRecord(canonicalRow, elderlyAccount),
        MedicationLogSyncSupport.REASON_DOSE_ALREADY_RECORDED);
  }

  private void validateElderlyNewDoseShape(UserPrincipal principal, Map<String, Object> record) {
    if (!principal.getId().equals(uuid(record.get("caregiver_id")))) {
      throw notFound();
    }
    MedicationLogStatus status;
    try {
      status = MedicationLogSyncSupport.parseStatus(record.get("status"));
    } catch (IllegalArgumentException ex) {
      throw badRequest("Estado de toma no válido.");
    }
    if (status != MedicationLogStatus.ADMINISTERED) {
      throw badRequest("El adulto mayor solo puede confirmar tomas ADMINISTERED.");
    }
    Object reason = record.get("exception_reason");
    if (reason != null
        && !reason.toString().isBlank()
        && !"null".equalsIgnoreCase(reason.toString())) {
      throw badRequest("La confirmación del adulto mayor no admite motivo de excepción.");
    }
    if (MedicationLogSyncSupport.epochMillis(record.get("administered_at")) == null) {
      throw badRequest("administered_at es obligatorio para confirmar una toma.");
    }
  }

  private void conflict(
      String table,
      String id,
      Map<String, Object> existing,
      long since,
      boolean deleting,
      List<SyncConflictException.Conflict> conflicts) {
    if (existing == null) return;
    boolean deleted = existing.get("deleted_at") != null;
    if (deleted && deleting) return;
    Long modified = SyncTimestamps.toEpochMillisOrNull(existing.get("updated_at"));
    if (deleted || (modified != null && modified > since)) {
      conflicts.add(new SyncConflictException.Conflict(table, id, deleted));
    }
  }

  private void authorize(
      UserPrincipal principal,
      String table,
      Map<String, Object> record,
      Map<String, Object> existing,
      Map<String, Map<String, Map<String, Object>>> pending,
      Set<String> deletedMembershipIds,
      boolean deleting,
      boolean elderlyAccount) {
    if (READ_ONLY.contains(table)) return;

    if ("medication_logs".equals(table)) {
      authorizeMedicationLog(principal, record, existing, pending, deleting, elderlyAccount);
      return;
    }

    UUID elderlyId = elderlyOf(table, record, pending);
    if (existing != null && !elderlyId.equals(elderlyOf(table, existing, Map.of()))) {
      if (table.equals("care_shifts")) {
        throw badRequest("No se puede cambiar elderly_id de este registro.");
      }
      if (table.equals("visits")) {
        throw badRequest("No se puede cambiar elderly_id de una visita.");
      }
      throw notFound();
    }
    var elderlies =
        jdbc.queryForList(
            "SELECT family_coordinator_id FROM elderlies WHERE id=:id AND deleted_at IS NULL FOR UPDATE",
            Map.of("id", elderlyId));
    if (elderlies.isEmpty()) throw notFound();

    Set<Role> actorRoles =
        activeRolesOf(
            elderlyId,
            principal.getId(),
            elderlies.getFirst().get("family_coordinator_id"),
            elderlyAccount);
    boolean isCoordinator = actorRoles.contains(Role.FAMILY_COORDINATOR);
    boolean isCaregiver = actorRoles.contains(Role.CAREGIVER);

    if (elderlyAccount) {
      throw notFound();
    }
    if (!isCoordinator && (!isCaregiver || OWNER_ONLY.contains(table))) {
      throw notFound();
    }

    if (table.equals("care_memberships") && record != existing) {
      authorizeCareMembershipMutation(record, existing);
    }
    if (table.equals("care_shifts") && record != existing) {
      UUID targetCaregiverId = uuid(record.get("caregiver_id"));
      boolean creating = existing == null;
      boolean reassigning =
          existing != null && !targetCaregiverId.equals(uuid(existing.get("caregiver_id")));
      if (creating || reassigning) {
        if (!isActiveCaregiverForElderly(
            elderlyId,
            targetCaregiverId,
            elderlies.getFirst().get("family_coordinator_id"),
            pending,
            deletedMembershipIds)) {
          throw badRequest("El cuidador destino debe estar activo en el mismo mayor.");
        }
      }
    }
    if (table.equals("time_entries")) {
      if (deleting) {
        throw badRequest("Los fichajes no se pueden eliminar.");
      }
      if (!isCaregiver) {
        throw new ResponseStatusException(
            HttpStatus.FORBIDDEN, "Solo los cuidadores activos pueden registrar fichajes.");
      }
      UUID actor = uuid(record.get("caregiver_id"));
      if (!actor.equals(principal.getId())) {
        throw notFound();
      }
      if (existing != null
          && !Objects.equals(
              actor.toString(), Objects.toString(existing.get("caregiver_id"), null))) {
        throw notFound();
      }
    }
    if (table.equals("family_messages")) {
      UUID senderId = uuid(record.get("sender_id"));
      if (!senderId.equals(principal.getId())) {
        throw notFound();
      }
      if (existing != null
          && !Objects.equals(
              record.get("sender_id").toString(),
              Objects.toString(existing.get("sender_id"), null))) {
        throw notFound();
      }
      if (record != existing) {
        String contentType =
            Objects.toString(record.get("content_type"), "text").trim().toLowerCase();
        if (!contentType.equals("text") && !contentType.equals("image")) {
          throw badRequest("content_type de mensaje no válido.");
        }
        String body = Objects.toString(record.get("body"), "").trim();
        String mediaUrl = Objects.toString(record.get("media_url"), "").trim();
        boolean hasMedia = !mediaUrl.isEmpty();
        if (contentType.equals("image")) {
          if (!hasMedia && body.isEmpty()) {
            throw badRequest("Un mensaje de imagen necesita media_url o caption.");
          }
        } else if (body.isEmpty()) {
          throw badRequest("El mensaje no puede estar vacío.");
        }
      }
    }
    if (table.equals("family_message_reads")) {
      UUID readerId = uuid(record.get("user_id"));
      if (!readerId.equals(principal.getId())) {
        throw notFound();
      }
      Map<String, Object> message =
          referenced("family_messages", record.get("message_id"), pending);
      if (!elderlyId.equals(uuid(message.get("elderly_id")))) {
        throw notFound();
      }
      if (existing != null
          && (!Objects.equals(
                  record.get("message_id").toString(),
                  Objects.toString(existing.get("message_id"), null))
              || !Objects.equals(
                  record.get("user_id").toString(),
                  Objects.toString(existing.get("user_id"), null)))) {
        throw badRequest("No se puede reasignar una lectura de mensaje.");
      }
    }
    // Every create/update re-checks the attendee (not only when it changes), so an edit can never
    // keep a member who was deactivated or revoked, including in this same batch. Deletes skip it.
    if (table.equals("visits") && record != existing) {
      UUID attendeeId = uuid(record.get("attendee_id"));
      if (!isActiveMemberOfElderly(
          elderlyId,
          attendeeId,
          elderlies.getFirst().get("family_coordinator_id"),
          pending,
          deletedMembershipIds)) {
        throw badRequest("La persona encargada debe ser un miembro activo del círculo.");
      }
    }
    if (record.get("caregiver_id") != null && !table.equals("care_shifts")) {
      UUID actor = uuid(record.get("caregiver_id"));
      if (!actor.equals(principal.getId())
          && activeRolesOf(
                  elderlyId, actor, elderlies.getFirst().get("family_coordinator_id"), false)
              .isEmpty()) {
        throw notFound();
      }
      if (!table.equals("daily_tasks")) {
        if (existing == null && !actor.equals(principal.getId())) throw notFound();
        if (existing != null
            && !Objects.equals(
                record.get("caregiver_id").toString(),
                Objects.toString(existing.get("caregiver_id"), null))) throw notFound();
      }
    }
    if (table.equals("prescription_scans")) {
      UUID coordinatorId = uuid(record.get("coordinator_id"));
      if (!coordinatorId.equals(principal.getId())) {
        throw notFound();
      }
      if (existing != null
          && !Objects.equals(
              record.get("coordinator_id").toString(),
              Objects.toString(existing.get("coordinator_id"), null))) {
        throw notFound();
      }
    }
    if (table.equals("logbook_attachments")) {
      if (!isCaregiver) {
        throw new ResponseStatusException(
            HttpStatus.FORBIDDEN,
            "Solo los cuidadores activos pueden gestionar adjuntos en la bitácora.");
      }
      if (record != existing) {
        validateLogbookAttachmentPayload(elderlyId, record, existing, pending);
      }
    }
    if (table.equals("custom_vital_types")) {
      if (!isCaregiver) {
        throw new ResponseStatusException(
            HttpStatus.FORBIDDEN,
            "Solo los cuidadores activos pueden crear constantes personalizadas.");
      }
      if (deleting) {
        throw badRequest("Las constantes personalizadas no se pueden eliminar.");
      }
      uuid(record.get("caregiver_id"));
      CustomVitalFields.validateCustomVitalType(record);
      if (existing != null
          && existing.get("deleted_at") == null
          && !CustomVitalFields.isIdenticalCustomVitalTypeReplay(record, existing)) {
        throw badRequest("Las constantes personalizadas no se pueden modificar.");
      }
    }
    if (table.equals("vital_signs") && deleting) {
      throw badRequest("Las constantes vitales registradas son inmutables y no pueden eliminarse.");
    }
    relation(record, "medication_id", "medications", elderlyId, pending);
    relation(record, "prescription_id", "prescriptions", elderlyId, pending);
    relation(record, "routine_id", "routines", elderlyId, pending);
    relation(record, "prescription_scan_id", "prescription_scans", elderlyId, pending);
    relation(record, "custom_vital_type_id", "custom_vital_types", elderlyId, pending);
    if (table.equals("vital_signs") && !deleting) {
      uuid(record.get("caregiver_id"));
      validateVitalSignPayload(record, existing, pending);
    }
  }

  /**
   * Authorize medication_logs by ficha + ability to record. Never requires matching the existing
   * row's caregiver_id (first-writer wins is enforced later as 409/noop).
   */
  private void authorizeMedicationLog(
      UserPrincipal principal,
      Map<String, Object> record,
      Map<String, Object> existing,
      Map<String, Map<String, Map<String, Object>>> pending,
      boolean deleting,
      boolean elderlyAccount) {
    if (deleting && elderlyAccount) {
      throw notFound();
    }
    Map<String, Object> prescription =
        resolvePrescription(uuid(record.get("prescription_id")), pending, /* allowDeleted */ true);
    if (prescription == null) {
      throw notFound();
    }
    UUID elderlyId = uuid(prescription.get("elderly_id"));
    var elderlies =
        jdbc.queryForList(
            "SELECT family_coordinator_id FROM elderlies WHERE id=:id AND deleted_at IS NULL FOR UPDATE",
            Map.of("id", elderlyId));
    if (elderlies.isEmpty()) throw notFound();

    Set<Role> actorRoles =
        activeRolesOf(
            elderlyId,
            principal.getId(),
            elderlies.getFirst().get("family_coordinator_id"),
            elderlyAccount);
    boolean isCoordinator = actorRoles.contains(Role.FAMILY_COORDINATOR);
    boolean isCaregiver = actorRoles.contains(Role.CAREGIVER);
    boolean isElderlyMember = actorRoles.contains(Role.ELDERLY);

    if (elderlyAccount) {
      if (!isElderlyMember) {
        throw notFound();
      }
      if (!ELDERLY_WRITABLE.contains("medication_logs")) {
        throw notFound();
      }
    } else if (!isCoordinator && !isCaregiver) {
      throw notFound();
    }

    if (existing != null && !MedicationLogSyncSupport.sameSlotKey(record, existing)) {
      Map<String, Object> existingRx =
          resolvePrescription(
              uuid(existing.get("prescription_id")), Map.of(), /* allowDeleted */ true);
      if (existingRx == null || !elderlyId.equals(uuid(existingRx.get("elderly_id")))) {
        throw notFound();
      }
    }

    if (existing == null) {
      UUID actor = uuid(record.get("caregiver_id"));
      if (elderlyAccount && !actor.equals(principal.getId())) {
        throw notFound();
      }
      if (!elderlyAccount
          && !actor.equals(principal.getId())
          && activeRolesOf(
                  elderlyId, actor, elderlies.getFirst().get("family_coordinator_id"), false)
              .isEmpty()) {
        throw notFound();
      }
    }
  }

  private void authorizeCareMembershipMutation(
      Map<String, Object> record, Map<String, Object> existing) {
    UUID memberUserId = uuid(record.get("user_id"));
    if (existing != null && !memberUserId.equals(uuid(existing.get("user_id")))) {
      throw badRequest("No se puede reasignar el usuario de una membresía.");
    }
    Map<String, Object> targetUser = row("users", memberUserId.toString(), false);
    if (targetUser == null || targetUser.get("deleted_at") != null) {
      throw badRequest("Usuario de membresía no válido.");
    }
    MembershipStatus status = parseMembershipStatus(record.get("status"));
    Set<Role> parsedRoles = CareMembership.parseRoles(Objects.toString(record.get("roles"), ""));
    Set<Role> existingRoles =
        existing == null
            ? EnumSet.noneOf(Role.class)
            : CareMembership.parseRoles(Objects.toString(existing.get("roles"), ""));
    boolean existingElderly = existingRoles.contains(Role.ELDERLY);
    boolean incomingElderly = parsedRoles.contains(Role.ELDERLY);

    if (incomingElderly && !existingElderly) {
      throw badRequest("El rol ELDERLY solo se concede por invitación, no por sync.");
    }
    if (existingElderly) {
      if (!incomingElderly || parsedRoles.size() != 1) {
        throw badRequest("No se puede cambiar el rol de una membresía de adulto mayor por sync.");
      }
      MembershipStatus existingStatus = parseMembershipStatus(existing.get("status"));
      if (status == MembershipStatus.ACTIVE
          && existingStatus != MembershipStatus.ACTIVE
          && existing.get("deleted_at") == null) {
        throw badRequest("No se puede reactivar una membresía de adulto mayor por sync.");
      }
      // Coordinator may revoke (REVOKED) while keeping ELDERLY in roles.
    } else if (status == MembershipStatus.ACTIVE && parsedRoles.isEmpty()) {
      throw badRequest("Una membresía activa debe incluir al menos un rol válido.");
    }
  }

  private UUID elderlyOf(
      String table,
      Map<String, Object> record,
      Map<String, Map<String, Map<String, Object>>> pending) {
    if (table.equals("medication_logs")) {
      Map<String, Object> prescription =
          resolvePrescription(uuid(record.get("prescription_id")), pending, false);
      return uuid(prescription.get("elderly_id"));
    }
    return uuid(record.get("elderly_id"));
  }

  private void relation(
      Map<String, Object> record,
      String column,
      String table,
      UUID elderlyId,
      Map<String, Map<String, Map<String, Object>>> pending) {
    if (record.get(column) == null) return;
    var related = referenced(table, record.get(column), pending);
    if (!elderlyId.equals(uuid(related.get("elderly_id")))) throw notFound();
  }

  private Map<String, Object> referenced(
      String table, Object id, Map<String, Map<String, Map<String, Object>>> pending) {
    String key = uuid(id).toString();
    var record = pending.getOrDefault(table, Map.of()).get(key);
    if (record != null) return record;
    record = row(table, key, false);
    if (record == null || record.get("deleted_at") != null) throw notFound();
    return record;
  }

  private Map<String, Object> resolvePrescription(
      UUID prescriptionId,
      Map<String, Map<String, Map<String, Object>>> pending,
      boolean allowDeleted) {
    String key = prescriptionId.toString();
    var pendingRow = pending.getOrDefault("prescriptions", Map.of()).get(key);
    if (pendingRow != null) {
      return pendingRow;
    }
    var rows =
        jdbc.queryForList(
            "SELECT * FROM prescriptions WHERE id=:id FOR UPDATE", Map.of("id", prescriptionId));
    if (rows.isEmpty()) {
      return null;
    }
    Map<String, Object> row = rows.getFirst();
    if (!allowDeleted && row.get("deleted_at") != null) {
      return null;
    }
    return row;
  }

  private Set<Role> activeRolesOf(
      UUID elderlyId, UUID userId, Object legacyCoordinatorId, boolean elderlyAccount) {
    var membershipRows =
        jdbc.queryForList(
            "SELECT roles, status, deleted_at FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor",
            Map.of("elderly", elderlyId, "actor", userId));

    // Soft-deleted rows must not block the legacy fallback: JPA repositories already hide them
    // via @SQLRestriction, and ElderlyAccessService falls through to family_coordinator_id /
    // caregiver_assignments when no live membership exists. Raw JDBC here used to keep those
    // tombstones and return empty roles → 404 "Registro no encontrado en tu ámbito" on sync.
    boolean hasLiveMembership = false;
    Set<Role> activeRoles = EnumSet.noneOf(Role.class);
    for (var row : membershipRows) {
      if (row.get("deleted_at") != null) {
        continue;
      }
      hasLiveMembership = true;
      if ("ACTIVE".equals(Objects.toString(row.get("status"), ""))) {
        activeRoles.addAll(CareMembership.parseRoles(Objects.toString(row.get("roles"), "")));
      }
    }
    if (hasLiveMembership) {
      return activeRoles;
    }

    if (elderlyAccount) {
      // No legacy operational fallback for elderly accounts.
      return EnumSet.noneOf(Role.class);
    }

    Set<Role> legacyRoles = EnumSet.noneOf(Role.class);
    if (legacyCoordinatorId != null && userId.equals(uuid(legacyCoordinatorId))) {
      legacyRoles.add(Role.FAMILY_COORDINATOR);
    }
    boolean assigned =
        !jdbc.queryForList(
                "SELECT id FROM caregiver_assignments WHERE elderly_id=:elderly AND caregiver_id=:actor AND status='ACTIVE' AND deleted_at IS NULL",
                Map.of("elderly", elderlyId, "actor", userId))
            .isEmpty();
    if (assigned) {
      legacyRoles.add(Role.CAREGIVER);
    }
    return legacyRoles;
  }

  private Map<String, Object> findMedicationLogByExactSlot(
      UUID prescriptionId, LocalDateTime scheduled) {
    if (scheduled == null) {
      return null;
    }
    var exact =
        jdbc.queryForList(
            """
            SELECT * FROM medication_logs
            WHERE prescription_id = :prescriptionId AND scheduled_time = :scheduled
            FOR UPDATE
            """,
            Map.of("prescriptionId", prescriptionId, "scheduled", scheduled));
    return exact.isEmpty() ? null : exact.getFirst();
  }

  private Map<String, Object> row(String table, String id, boolean lock) {
    var rows =
        jdbc.queryForList(
            "SELECT * FROM " + table + " WHERE id=:id" + (lock ? " FOR UPDATE" : ""),
            Map.of("id", uuid(id)));
    return rows.isEmpty() ? null : rows.getFirst();
  }

  private UUID uuid(Object value) {
    try {
      return UUID.fromString(Objects.toString(value, ""));
    } catch (IllegalArgumentException ex) {
      throw badRequest("Identificador UUID no válido.");
    }
  }

  private ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  private ResponseStatusException notFound() {
    return new ResponseStatusException(
        HttpStatus.NOT_FOUND, "Registro no encontrado en tu ámbito.");
  }

  private MembershipStatus parseMembershipStatus(Object rawStatus) {
    try {
      return MembershipStatus.valueOf(Objects.toString(rawStatus, "").trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw badRequest("Estado de membresía no válido.");
    }
  }

  private LocalTime toLocalTime(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof LocalTime localTime) {
      return localTime;
    }
    if (value instanceof java.sql.Time time) {
      return time.toLocalTime();
    }
    return LocalTime.parse(value.toString());
  }

  private LocalDate toLocalDate(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof LocalDate localDate) {
      return localDate;
    }
    if (value instanceof java.sql.Date date) {
      return date.toLocalDate();
    }
    String text = value.toString();
    if (text.isBlank() || "null".equalsIgnoreCase(text)) {
      return null;
    }
    return LocalDate.parse(text);
  }

  private record EffectiveMembership(
      String id, Set<Role> roles, MembershipStatus status, boolean deleted) {}

  private void validateLogbookAttachmentPayload(
      UUID elderlyId,
      Map<String, Object> record,
      Map<String, Object> existing,
      Map<String, Map<String, Map<String, Object>>> pending) {
    AttachmentEntryType entryType;
    try {
      entryType =
          AttachmentEntryType.valueOf(
              Objects.toString(record.get("entry_type"), "").trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw badRequest("entry_type de adjunto no válido.");
    }

    UUID entryId = uuid(record.get("entry_id"));
    String parentTable = entryType == AttachmentEntryType.INCIDENT ? "incidents" : "vital_signs";
    Map<String, Object> parent = referenced(parentTable, entryId, pending);
    if (!elderlyId.equals(uuid(parent.get("elderly_id")))) {
      throw notFound();
    }

    if (existing != null
        && (!entryType.name().equalsIgnoreCase(Objects.toString(existing.get("entry_type"), ""))
            || !entryId.equals(uuid(existing.get("entry_id"))))) {
      throw badRequest("No se puede reasignar un archivo adjunto a otro registro.");
    }

    String fileName = Objects.toString(record.get("file_name"), "").trim();
    if (fileName.isEmpty() || fileName.length() > 255) {
      throw badRequest("file_name del archivo adjunto no válido.");
    }

    String normalizedMime =
        LogbookAttachmentService.normalizeMimeType(Objects.toString(record.get("mime_type"), null));
    if (normalizedMime == null) {
      throw badRequest("Formato de archivo adjunto no permitido. Solo JPG, PNG y PDF.");
    }

    Object rawSize = record.get("file_size");
    if (!(rawSize instanceof Number sizeNumber)) {
      throw badRequest("file_size del archivo adjunto no válido.");
    }
    long fileSize = sizeNumber.longValue();
    if (fileSize <= 0 || fileSize > LogbookAttachmentService.MAX_FILE_SIZE_BYTES) {
      throw badRequest("El tamaño del archivo adjunto debe estar entre 1 byte y 5 MB.");
    }
  }

  private void rejectDuplicateCustomVitalTypesInBatch(
      Map<String, Map<String, Map<String, Object>>> pending) {
    Map<String, Map<String, Object>> customVitals = pending.get("custom_vital_types");
    if (customVitals == null || customVitals.isEmpty()) {
      return;
    }
    Set<String> seen = new HashSet<>();
    for (var entry : customVitals.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      Map<String, Object> record = entry.getValue();
      UUID elderlyId = uuid(record.get("elderly_id"));
      String normalizedName = CustomVitalFields.normalizeName(record.get("name"));
      if (normalizedName.isEmpty()) {
        continue;
      }
      String key = elderlyId + "|" + normalizedName;
      if (!seen.add(key)) {
        throw badRequest(
            "El lote contiene dos constantes personalizadas con el mismo nombre para el adulto mayor.");
      }
    }
  }

  private void handleCustomVitalTypeConflicts(
      String localId,
      Map<String, Object> record,
      Map<String, Object> existingById,
      long since,
      List<SyncConflictException.Conflict> conflicts) {
    if (existingById != null) {
      if (existingById.get("deleted_at") != null) {
        conflicts.add(new SyncConflictException.Conflict("custom_vital_types", localId, true));
        return;
      }
      if (CustomVitalFields.isIdenticalCustomVitalTypeReplay(record, existingById)) {
        return;
      }
      conflict("custom_vital_types", localId, existingById, since, false, conflicts);
      return;
    }

    UUID elderlyId = uuid(record.get("elderly_id"));
    String normalizedName = CustomVitalFields.normalizeName(record.get("name"));
    var existingByName =
        jdbc.queryForList(
            """
            SELECT * FROM custom_vital_types
            WHERE elderly_id = :elderlyId AND normalized_name = :normalizedName AND deleted_at IS NULL
            FOR UPDATE
            """,
            Map.of("elderlyId", elderlyId, "normalizedName", normalizedName));
    if (!existingByName.isEmpty()) {
      conflicts.add(
          new SyncConflictException.Conflict(
              "custom_vital_types",
              localId,
              false,
              CustomVitalFields.toPullRecord(existingByName.getFirst()),
              CustomVitalFields.REASON_ALREADY_EXISTS));
    }
  }

  private void validateVitalSignPayload(
      Map<String, Object> record,
      Map<String, Object> existing,
      Map<String, Map<String, Map<String, Object>>> pending) {
    VitalSignType type = CustomVitalFields.parseVitalSignType(record.get("type"));
    Object rawPrimary = record.get("value_primary");
    if (!(rawPrimary instanceof Number primaryNum) || !Double.isFinite(primaryNum.doubleValue())) {
      throw badRequest("value_primary de la constante vital no es válido.");
    }
    if (SyncTimestamps.parseDateTimeMillis(record.get("measured_at")) == null) {
      throw badRequest("measured_at de la constante vital no es válido.");
    }

    Object rawCustomTypeId = record.get("custom_vital_type_id");
    String customName = CustomVitalFields.cleanNullableText(record.get("custom_name"));

    if (type == VitalSignType.CUSTOM) {
      if (rawCustomTypeId == null) {
        throw badRequest("custom_vital_type_id es obligatorio para constantes personalizadas.");
      }
      if (record.get("value_secondary") != null) {
        throw badRequest("Las constantes personalizadas no admiten value_secondary.");
      }
      String unit = CustomVitalFields.cleanText(record.get("unit"));
      if (unit.length() > CustomVitalFields.UNIT_MAX) {
        throw badRequest(
            "La unidad de medida no puede superar " + CustomVitalFields.UNIT_MAX + " caracteres.");
      }
      Map<String, Object> customType = referenced("custom_vital_types", rawCustomTypeId, pending);
      if (customName != null) {
        if (customName.length() > CustomVitalFields.NAME_MAX) {
          throw badRequest(
              "custom_name no puede superar " + CustomVitalFields.NAME_MAX + " caracteres.");
        }
        if (!CustomVitalFields.normalizeName(customName)
            .equals(CustomVitalFields.normalizeName(customType.get("name")))) {
          throw badRequest("custom_name no coincide con la constante personalizada.");
        }
      }
    } else {
      if (rawCustomTypeId != null || customName != null) {
        throw badRequest("Solo las constantes de tipo CUSTOM admiten custom_vital_type_id.");
      }
    }

    if (existing != null
        && existing.get("deleted_at") == null
        && !CustomVitalFields.isIdenticalVitalSignReplay(record, existing)) {
      throw badRequest(
          "Las constantes vitales registradas son inmutables y no pueden modificarse.");
    }
  }

  private void validateCareShiftPayloads(Map<String, Map<String, Map<String, Object>>> pending) {
    Map<String, Map<String, Object>> upserts = pending.get("care_shifts");
    if (upserts == null) {
      return;
    }
    for (var entry : upserts.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      CareShiftFields.validate(entry.getValue());
    }
  }

  private void validateTimeEntryPayloads(
      Map<String, Map<String, Map<String, Object>>> pending, long dbNowMs) {
    Map<String, Map<String, Object>> upserts = pending.get("time_entries");
    if (upserts == null) {
      return;
    }
    for (var entry : upserts.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      Map<String, Object> existing = row("time_entries", entry.getKey(), false);
      TimeEntryFields.validateRecord(entry.getValue(), existing, dbNowMs);
    }
  }

  private void validateUniqueOpenTimeEntries(
      UUID caregiverId,
      Map<String, Map<String, Map<String, Object>>> pending,
      List<SyncConflictException.Conflict> conflicts) {
    Map<String, Map<String, Object>> upserts = pending.get("time_entries");
    if (upserts == null || upserts.isEmpty()) {
      return;
    }

    List<String> openIdsInBatch = new ArrayList<>();
    Set<String> closedIdsInBatch = new HashSet<>();
    for (var entry : upserts.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      TimeEntryStatus status = TimeEntryFields.parseStatus(entry.getValue().get("status"));
      if (status == TimeEntryStatus.OPEN) {
        openIdsInBatch.add(entry.getKey());
      } else {
        closedIdsInBatch.add(entry.getKey());
      }
    }

    if (openIdsInBatch.size() > 1) {
      throw badRequest("No puede haber dos fichajes en curso a la vez.");
    }
    if (openIdsInBatch.isEmpty()) {
      return;
    }

    String newOpenId = openIdsInBatch.getFirst();
    var existingOpens =
        jdbc.queryForList(
            """
            SELECT * FROM time_entries
            WHERE caregiver_id = :caregiverId
              AND status = 'OPEN'
              AND clock_out_at IS NULL
              AND deleted_at IS NULL
              AND id <> :newOpenId
            FOR UPDATE
            """,
            Map.of("caregiverId", caregiverId, "newOpenId", UUID.fromString(newOpenId)));
    for (var existingOpen : existingOpens) {
      String existingId = SyncTimestamps.uuidToString(existingOpen.get("id"));
      if (!closedIdsInBatch.contains(existingId)) {
        conflicts.add(
            new SyncConflictException.Conflict(
                "time_entries",
                newOpenId,
                true,
                TimeEntryFields.toPullRecord(existingOpen),
                TimeEntryFields.REASON_ALREADY_OPEN));
        break;
      }
    }
  }

  private void validateVisitPayloads(Map<String, Map<String, Map<String, Object>>> pending) {
    Map<String, Map<String, Object>> upserts = pending.get("visits");
    if (upserts == null) {
      return;
    }
    for (var entry : upserts.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      VisitFields.validate(entry.getValue());
    }
  }

  private void validatePantryPayloads(Map<String, Map<String, Map<String, Object>>> pending) {
    Map<String, Map<String, Object>> upserts = pending.get("pantry_items");
    if (upserts == null) {
      return;
    }
    for (var entry : upserts.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      Map<String, Object> existing = row("pantry_items", entry.getKey(), false);
      boolean legacyNullQuantity = existing != null && existing.get("quantity") == null;
      PantryItemFields.validate(entry.getValue(), legacyNullQuantity);
    }
  }

  /**
   * Active member (any role) of the elderly's circle, considering membership changes in the same
   * batch.
   */
  private boolean isActiveMemberOfElderly(
      UUID elderlyId,
      UUID userId,
      Object legacyCoordinatorId,
      Map<String, Map<String, Map<String, Object>>> pending,
      Set<String> deletedMembershipIds) {
    EffectiveMembership batchMembership =
        effectiveMembershipConsideringBatch(elderlyId, userId, pending, deletedMembershipIds);
    if (batchMembership != null) {
      return !batchMembership.deleted()
          && batchMembership.status() == MembershipStatus.ACTIVE
          && !batchMembership.roles().isEmpty();
    }
    return !activeRolesOf(elderlyId, userId, legacyCoordinatorId, false).isEmpty();
  }

  /**
   * Active CAREGIVER for the elderly, considering pending membership upserts/deletes in the same
   * batch so a revoked/suspended destination in-flight is rejected.
   */
  private boolean isActiveCaregiverForElderly(
      UUID elderlyId,
      UUID caregiverId,
      Object legacyCoordinatorId,
      Map<String, Map<String, Map<String, Object>>> pending,
      Set<String> deletedMembershipIds) {
    EffectiveMembership batchMembership =
        effectiveMembershipConsideringBatch(elderlyId, caregiverId, pending, deletedMembershipIds);
    if (batchMembership != null) {
      return !batchMembership.deleted()
          && batchMembership.status() == MembershipStatus.ACTIVE
          && batchMembership.roles().contains(Role.CAREGIVER);
    }

    Set<Role> roles = activeRolesOf(elderlyId, caregiverId, legacyCoordinatorId, false);
    return roles.contains(Role.CAREGIVER);
  }

  private EffectiveMembership effectiveMembershipConsideringBatch(
      UUID elderlyId,
      UUID caregiverId,
      Map<String, Map<String, Map<String, Object>>> pending,
      Set<String> deletedMembershipIds) {
    Map<String, Map<String, Object>> membershipUpserts =
        pending.getOrDefault("care_memberships", Map.of());
    for (var entry : membershipUpserts.entrySet()) {
      Map<String, Object> record = entry.getValue();
      if (!elderlyId.equals(uuid(record.get("elderly_id")))) {
        continue;
      }
      if (!caregiverId.equals(uuid(record.get("user_id")))) {
        continue;
      }
      return new EffectiveMembership(
          entry.getKey(),
          CareMembership.parseRoles(Objects.toString(record.get("roles"), "")),
          parseMembershipStatus(record.get("status")),
          false);
    }

    Map<String, Object> existingMembership = membershipRow(elderlyId, caregiverId);
    if (existingMembership == null) {
      return null;
    }
    String membershipId = uuid(existingMembership.get("id")).toString();
    if (deletedMembershipIds.contains(membershipId)) {
      return new EffectiveMembership(
          membershipId,
          CareMembership.parseRoles(Objects.toString(existingMembership.get("roles"), "")),
          parseMembershipStatus(existingMembership.get("status")),
          true);
    }
    return null;
  }

  private Map<String, Object> membershipRow(UUID elderlyId, UUID userId) {
    var rows =
        jdbc.queryForList(
            "SELECT id, roles, status, deleted_at FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor",
            Map.of("elderly", elderlyId, "actor", userId));
    return rows.isEmpty() ? null : rows.getFirst();
  }

  private void validateCareMembershipCoordinatorInvariants(
      PushRequest request, Map<String, Map<String, Map<String, Object>>> pending) {
    if (!pending.containsKey("care_memberships")) {
      return;
    }
    Map<String, Map<String, Object>> upserts = pending.get("care_memberships");
    List<String> deletedList = request.getChanges().get("care_memberships").getDeleted();
    Set<String> deletedIds = deletedList == null ? Set.of() : new HashSet<>(deletedList);

    Set<UUID> affectedElderlyIds = new HashSet<>();
    for (var record : upserts.values()) {
      affectedElderlyIds.add(uuid(record.get("elderly_id")));
    }
    for (String deletedId : deletedIds) {
      Map<String, Object> existing = row("care_memberships", deletedId, true);
      if (existing != null) {
        affectedElderlyIds.add(uuid(existing.get("elderly_id")));
      }
    }

    for (UUID elderlyId : affectedElderlyIds.stream().sorted().toList()) {
      var dbRows =
          jdbc.queryForList(
              "SELECT id, user_id, roles, status, deleted_at FROM care_memberships WHERE elderly_id = :elderlyId FOR UPDATE",
              Map.of("elderlyId", elderlyId));

      Map<UUID, EffectiveMembership> byUser = new HashMap<>();
      for (var dbRow : dbRows) {
        String rowId = uuid(dbRow.get("id")).toString();
        UUID rowUserId = uuid(dbRow.get("user_id"));
        Set<Role> rowRoles = CareMembership.parseRoles(Objects.toString(dbRow.get("roles"), ""));
        MembershipStatus rowStatus = parseMembershipStatus(dbRow.get("status"));
        boolean isDeleted = dbRow.get("deleted_at") != null || deletedIds.contains(rowId);
        byUser.put(rowUserId, new EffectiveMembership(rowId, rowRoles, rowStatus, isDeleted));
      }

      if (dbRows.isEmpty()) {
        var elderlyRows =
            jdbc.queryForList(
                "SELECT family_coordinator_id FROM elderlies WHERE id = :id AND deleted_at IS NULL",
                Map.of("id", elderlyId));
        if (!elderlyRows.isEmpty() && elderlyRows.getFirst().get("family_coordinator_id") != null) {
          UUID legacyCoord = uuid(elderlyRows.getFirst().get("family_coordinator_id"));
          byUser.put(
              legacyCoord,
              new EffectiveMembership(
                  "", EnumSet.of(Role.FAMILY_COORDINATOR), MembershipStatus.ACTIVE, false));
        }
      }

      for (var entry : upserts.entrySet()) {
        var record = entry.getValue();
        if (!elderlyId.equals(uuid(record.get("elderly_id")))) {
          continue;
        }
        UUID recordUserId = uuid(record.get("user_id"));
        Set<Role> recordRoles =
            CareMembership.parseRoles(Objects.toString(record.get("roles"), ""));
        MembershipStatus recordStatus = parseMembershipStatus(record.get("status"));
        byUser.put(
            recordUserId,
            new EffectiveMembership(entry.getKey(), recordRoles, recordStatus, false));
      }

      long activeCoordinators =
          byUser.values().stream()
              .filter(
                  m ->
                      !m.deleted()
                          && m.status() == MembershipStatus.ACTIVE
                          && m.roles().contains(Role.FAMILY_COORDINATOR))
              .count();

      if (activeCoordinators < 1) {
        throw badRequest("El adulto mayor debe conservar al menos un coordinador familiar activo.");
      }
    }
  }
}
