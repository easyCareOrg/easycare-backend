package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.sync.dto.PushRequest;
import com.oreodoble.easycare_backend.sync.dto.TableChanges;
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
          "visits",
          "medications",
          "prescriptions",
          "routines",
          "daily_tasks",
          "medication_logs",
          "incidents",
          "vital_signs",
          "handover_audios",
          "handover_extractions",
          "log_entries");
  private static final Set<String> READ_ONLY =
      Set.of("users", "elderlies", "caregiver_assignments", "care_alerts");
  private static final Set<String> OWNER_ONLY =
      Set.of(
          "care_memberships", "care_shifts", "visits", "medications", "prescriptions", "routines");
  private final NamedParameterJdbcTemplate jdbc;

  public void validate(UserPrincipal principal, PushRequest request) {
    long dbNow = SyncClocks.currentEpochMillis(jdbc);
    if (request.getLastPulledAt() == null
        || request.getLastPulledAt() < 0
        || request.getLastPulledAt() > dbNow + 1000) {
      throw badRequest("lastPulledAt debe proceder de un pull válido.");
    }
    // Serialize sync batches, including concurrent creations of the same client-generated UUID.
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
    Set<String> deletedMembershipIds = new HashSet<>();
    TableChanges membershipChanges = request.getChanges().get("care_memberships");
    if (membershipChanges != null && membershipChanges.getDeleted() != null) {
      for (String id : membershipChanges.getDeleted()) {
        deletedMembershipIds.add(uuid(id).toString());
      }
    }

    List<SyncConflictException.Conflict> conflicts = new ArrayList<>();
    for (String table : pending.keySet().stream().sorted().toList()) {
      for (var entry :
          pending.get(table).entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
        Map<String, Object> existing = row(table, entry.getKey(), true);
        authorize(principal, table, entry.getValue(), existing, pending, deletedMembershipIds);
        conflict(table, entry.getKey(), existing, request.getLastPulledAt(), false, conflicts);
      }
      List<String> deleted = request.getChanges().get(table).getDeleted();
      if (deleted == null) continue;
      for (String id : deleted.stream().sorted().toList()) {
        uuid(id);
        if (pending.get(table).containsKey(id))
          throw badRequest("El mismo id se modifica y elimina.");
        Map<String, Object> existing = row(table, id, true);
        if (existing == null) continue; // Idempotent retry of a delete.
        authorize(principal, table, existing, existing, pending, deletedMembershipIds);
        conflict(table, id, existing, request.getLastPulledAt(), true, conflicts);
      }
    }
    if (!conflicts.isEmpty()) throw new SyncConflictException(conflicts);
    validateCareMembershipCoordinatorInvariants(request, pending);
    validateCareShiftPayloads(pending);
    validateVisitPayloads(pending);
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
      Set<String> deletedMembershipIds) {
    if (READ_ONLY.contains(table)) return;
    UUID elderlyId = elderlyOf(table, record, pending);
    if (existing != null && !elderlyId.equals(elderlyOf(table, existing, Map.of()))) {
      if (table.equals("care_shifts")) {
        throw badRequest("No se puede cambiar elderly_id de un turno.");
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
            elderlyId, principal.getId(), elderlies.getFirst().get("family_coordinator_id"));
    boolean isCoordinator = actorRoles.contains(Role.FAMILY_COORDINATOR);
    boolean isCaregiver = actorRoles.contains(Role.CAREGIVER);

    if (!isCoordinator && (!isCaregiver || OWNER_ONLY.contains(table))) throw notFound();
    if (table.equals("care_memberships") && record != existing) {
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
      if (status == MembershipStatus.ACTIVE && parsedRoles.isEmpty()) {
        throw badRequest("Una membresía activa debe incluir al menos un rol válido.");
      }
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
          && activeRolesOf(elderlyId, actor, elderlies.getFirst().get("family_coordinator_id"))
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
    relation(record, "medication_id", "medications", elderlyId, pending);
    relation(record, "prescription_id", "prescriptions", elderlyId, pending);
    relation(record, "routine_id", "routines", elderlyId, pending);
  }

  private UUID elderlyOf(
      String table,
      Map<String, Object> record,
      Map<String, Map<String, Map<String, Object>>> pending) {
    if (table.equals("medication_logs")) {
      Map<String, Object> prescription =
          referenced("prescriptions", record.get("prescription_id"), pending);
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

  private Set<Role> activeRolesOf(UUID elderlyId, UUID userId, Object legacyCoordinatorId) {
    var membershipRows =
        jdbc.queryForList(
            "SELECT roles, status, deleted_at FROM care_memberships WHERE elderly_id=:elderly AND user_id=:actor",
            Map.of("elderly", elderlyId, "actor", userId));

    if (!membershipRows.isEmpty()) {
      Set<Role> activeRoles = EnumSet.noneOf(Role.class);
      for (var row : membershipRows) {
        if (row.get("deleted_at") == null
            && "ACTIVE".equals(Objects.toString(row.get("status"), ""))) {
          activeRoles.addAll(CareMembership.parseRoles(Objects.toString(row.get("roles"), "")));
        }
      }
      return activeRoles;
    }

    // Fallback de transición para registros legacy insertados vía SQL crudo sin membresía aún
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

  private record EffectiveMembership(
      String id, Set<Role> roles, MembershipStatus status, boolean deleted) {}

  private void validateCareShiftPayloads(Map<String, Map<String, Map<String, Object>>> pending) {
    Map<String, Map<String, Object>> upserts = pending.get("care_shifts");
    if (upserts == null) {
      return;
    }
    for (var entry : upserts.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
      CareShiftFields.validate(entry.getValue());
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
    return !activeRolesOf(elderlyId, userId, legacyCoordinatorId).isEmpty();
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

    Set<Role> roles = activeRolesOf(elderlyId, caregiverId, legacyCoordinatorId);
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
    // No membership mutation in this batch for this user: fall through to activeRolesOf.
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
