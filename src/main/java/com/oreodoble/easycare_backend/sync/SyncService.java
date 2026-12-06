package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.CareShift;
import com.oreodoble.easycare_backend.model.CaregiverAssignment;
import com.oreodoble.easycare_backend.model.CustomVitalType;
import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.FamilyMessage;
import com.oreodoble.easycare_backend.model.FamilyMessageRead;
import com.oreodoble.easycare_backend.model.HandoverAudio;
import com.oreodoble.easycare_backend.model.HandoverExtraction;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.LogEntry;
import com.oreodoble.easycare_backend.model.LogbookAttachment;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.PantryItem;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.PrescriptionScan;
import com.oreodoble.easycare_backend.model.PrescriptionScanItem;
import com.oreodoble.easycare_backend.model.Routine;
import com.oreodoble.easycare_backend.model.TimeEntry;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.Visit;
import com.oreodoble.easycare_backend.model.VitalSign;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.AttachmentEntryType;
import com.oreodoble.easycare_backend.model.enums.AttachmentUploadStatus;
import com.oreodoble.easycare_backend.model.enums.AttachmentUrlType;
import com.oreodoble.easycare_backend.model.enums.AudioProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.AudioUrlType;
import com.oreodoble.easycare_backend.model.enums.CareShiftAssignmentType;
import com.oreodoble.easycare_backend.model.enums.IncidentSeverity;
import com.oreodoble.easycare_backend.model.enums.IncidentType;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import com.oreodoble.easycare_backend.model.enums.MedicationLogStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.PantryItemStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanFailureCode;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanItemStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanUrlType;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.model.enums.RoutineRecurrence;
import com.oreodoble.easycare_backend.model.enums.TaskStatus;
import com.oreodoble.easycare_backend.model.enums.TimeEntryStatus;
import com.oreodoble.easycare_backend.model.enums.VisitModality;
import com.oreodoble.easycare_backend.model.enums.VitalSignType;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.CareAlertService;
import com.oreodoble.easycare_backend.service.CloudinaryStorageService;
import com.oreodoble.easycare_backend.service.FamilyChatService;
import com.oreodoble.easycare_backend.service.FamilyMessageMediaService;
import com.oreodoble.easycare_backend.service.HandoverAudioProcessingService;
import com.oreodoble.easycare_backend.service.LogbookAttachmentService;
import com.oreodoble.easycare_backend.service.PrescriptionScanProcessingService;
import com.oreodoble.easycare_backend.service.PrescriptionScanService;
import com.oreodoble.easycare_backend.sync.dto.PullResponse;
import com.oreodoble.easycare_backend.sync.dto.PushRequest;
import com.oreodoble.easycare_backend.sync.dto.TableChanges;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class SyncService {

  private static final List<String> TABLE_ORDER =
      List.of(
          "users",
          "elderlies",
          "caregiver_assignments",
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
          "care_alerts",
          "family_messages",
          "family_message_reads");

  private static final Set<String> ELDERLY_PULL_TABLES =
      Set.of(
          "users",
          "elderlies",
          "care_memberships",
          "medications",
          "prescriptions",
          "routines",
          "daily_tasks",
          "medication_logs",
          "visits",
          "pantry_items");

  /** Placeholder stored instead of device {@code file://} paths during metadata sync. */
  private static final String LOCAL_AUDIO_PLACEHOLDER = "pending://local";

  private static final String LOCAL_IMAGE_PLACEHOLDER = "pending://local";

  private final EntityManager entityManager;
  private final HandoverAudioProcessingService handoverAudioProcessingService;
  private final PrescriptionScanProcessingService prescriptionScanProcessingService;
  private final PrescriptionScanService prescriptionScanService;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final CareAlertService careAlertService;
  private final FamilyChatService familyChatService;
  private final LogbookAttachmentService logbookAttachmentService;
  private final SyncPushGuard pushGuard;
  private final NamedParameterJdbcTemplate jdbc;

  @Transactional(readOnly = true)
  public PullResponse pull(UserPrincipal principal, Long lastPulledAt) {
    // Cursor must come from DB clock: updated_at/deleted_at are DB timestamps, and the JVM
    // host can skew against a Dockerized Postgres enough to hide conflicts and tombstones.
    long now = SyncClocks.currentEpochMillis(jdbc);
    LocalDateTime since = SyncTimestamps.fromEpochMillis(lastPulledAt);
    SyncScope scope = resolveScope(principal, since);

    Map<String, TableChanges> changes = new LinkedHashMap<>();
    for (String table : TABLE_ORDER) {
      changes.put(table, pullTable(table, since, scope));
    }

    return new PullResponse(changes, now);
  }

  @Transactional
  public void push(UserPrincipal principal, PushRequest request) {
    if (request.getChanges() == null || request.getChanges().isEmpty()) {
      return;
    }

    Set<String> noopRecordIds = pushGuard.validate(principal, request);

    for (String table : TABLE_ORDER) {
      TableChanges tableChanges = request.getChanges().get(table);
      if (tableChanges == null) {
        continue;
      }

      if ("time_entries".equals(table)) {
        applyTimeEntriesOrdered(tableChanges, noopRecordIds, principal.getId());
        applyDeletes(table, tableChanges.getDeleted());
        continue;
      }

      applyCreatesAndUpdates(table, tableChanges.getCreated(), noopRecordIds, principal.getId());
      applyCreatesAndUpdates(table, tableChanges.getUpdated(), noopRecordIds, principal.getId());
      applyDeletes(table, tableChanges.getDeleted());
    }
  }

  private SyncScope resolveScope(UserPrincipal principal, LocalDateTime since) {
    UUID userId = principal.getId();
    Set<UUID> elderlyIds = new HashSet<>();
    Set<UUID> coordinatorElderlyIds = new HashSet<>();
    Set<UUID> demotedCoordinatorElderlyIds = new HashSet<>();
    Set<UUID> userIds = new HashSet<>();
    Set<UUID> revokedElderlyIds = new HashSet<>();
    userIds.add(userId);

    // Account role drives the restricted elderly sync profile even after membership revocation.
    boolean elderlyProfile = principal.getRole() == Role.ELDERLY;
    if (elderlyProfile) {
      @SuppressWarnings("unchecked")
      List<Object> elderlyMembershipIds =
          entityManager
              .createNativeQuery(
                  """
                  SELECT elderly_id FROM care_memberships
                  WHERE user_id = :userId
                    AND status = 'ACTIVE'
                    AND deleted_at IS NULL
                    AND roles LIKE '%ELDERLY%'
                  """)
              .setParameter("userId", userId)
              .getResultList();
      if (elderlyMembershipIds.size() > 1) {
        throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.CONFLICT,
            "Cuenta de adulto mayor con más de una ficha activa");
      }
      for (Object id : elderlyMembershipIds) {
        if (id != null) {
          elderlyIds.add(SyncTimestamps.parseUuid(id));
        }
      }
    } else {
      @SuppressWarnings("unchecked")
      List<Object> membershipElderlyIds =
          entityManager
              .createNativeQuery(
                  """
                  SELECT elderly_id FROM care_memberships
                  WHERE user_id = :userId
                    AND status = 'ACTIVE'
                    AND deleted_at IS NULL
                    AND roles NOT LIKE '%ELDERLY%'
                  UNION
                  SELECT ca.elderly_id FROM caregiver_assignments ca
                  WHERE ca.caregiver_id = :userId
                    AND ca.status = 'ACTIVE'
                    AND ca.deleted_at IS NULL
                    AND NOT EXISTS (
                      SELECT 1 FROM care_memberships cm
                      WHERE cm.elderly_id = ca.elderly_id AND cm.user_id = ca.caregiver_id
                    )
                  UNION
                  SELECT e.id FROM elderlies e
                  WHERE e.family_coordinator_id = :userId
                    AND e.deleted_at IS NULL
                    AND NOT EXISTS (
                      SELECT 1 FROM care_memberships cm
                      WHERE cm.elderly_id = e.id AND cm.user_id = e.family_coordinator_id
                    )
                  """)
              .setParameter("userId", userId)
              .getResultList();

      for (Object id : membershipElderlyIds) {
        if (id != null) {
          elderlyIds.add(SyncTimestamps.parseUuid(id));
        }
      }

      @SuppressWarnings("unchecked")
      List<Object> coordElderlyIds =
          entityManager
              .createNativeQuery(
                  """
                  SELECT elderly_id FROM care_memberships
                  WHERE user_id = :userId
                    AND status = 'ACTIVE'
                    AND deleted_at IS NULL
                    AND roles LIKE '%FAMILY_COORDINATOR%'
                  UNION
                  SELECT e.id FROM elderlies e
                  WHERE e.family_coordinator_id = :userId
                    AND e.deleted_at IS NULL
                    AND NOT EXISTS (
                      SELECT 1 FROM care_memberships cm
                      WHERE cm.elderly_id = e.id AND cm.user_id = e.family_coordinator_id AND cm.deleted_at IS NULL
                    )
                  """)
              .setParameter("userId", userId)
              .getResultList();

      for (Object id : coordElderlyIds) {
        if (id != null) {
          coordinatorElderlyIds.add(SyncTimestamps.parseUuid(id));
        }
      }
      coordinatorElderlyIds.retainAll(elderlyIds);
    }

    Set<UUID> fullSyncElderlyIds = new HashSet<>();
    Set<UUID> fullSyncUserIds = new HashSet<>();

    if (since != null) {
      var sinceParams = new MapSqlParameterSource("userId", userId).addValue("since", since);
      String revokedSql =
          elderlyProfile
              ? """
              SELECT DISTINCT elderly_id FROM care_memberships
              WHERE user_id = :userId
                AND roles LIKE '%ELDERLY%'
                AND (status <> 'ACTIVE' OR deleted_at IS NOT NULL)
                AND (updated_at > CAST(:since AS timestamp) OR deleted_at > CAST(:since AS timestamp))
              """
              : """
              SELECT DISTINCT elderly_id FROM care_memberships
              WHERE user_id = :userId
                AND (status <> 'ACTIVE' OR deleted_at IS NOT NULL)
                AND (updated_at > CAST(:since AS timestamp) OR deleted_at > CAST(:since AS timestamp))
              """;
      List<UUID> revoked =
          jdbc.query(
              revokedSql,
              sinceParams,
              (rs, rowNum) -> SyncTimestamps.parseUuid(rs.getObject("elderly_id")));
      revokedElderlyIds.addAll(revoked);
      revokedElderlyIds.removeAll(elderlyIds);

      String activatedSql =
          elderlyProfile
              ? """
              SELECT DISTINCT elderly_id FROM care_memberships
              WHERE user_id = :userId
                AND status = 'ACTIVE'
                AND deleted_at IS NULL
                AND roles LIKE '%ELDERLY%'
                AND updated_at > CAST(:since AS timestamp)
              """
              : """
              SELECT DISTINCT elderly_id FROM care_memberships
              WHERE user_id = :userId
                AND status = 'ACTIVE'
                AND deleted_at IS NULL
                AND updated_at > CAST(:since AS timestamp)
              """;
      List<UUID> newlyActivated =
          jdbc.query(
              activatedSql,
              sinceParams,
              (rs, rowNum) -> SyncTimestamps.parseUuid(rs.getObject("elderly_id")));
      fullSyncElderlyIds.addAll(newlyActivated);
      fullSyncElderlyIds.retainAll(elderlyIds);

      // Miembros que se han unido (o reactivado) en círculos ya sincronizados: su fila de users
      // puede ser más antigua que el cursor (p. ej. un usuario ya onboarded que acepta una
      // invitación como FAMILY_COORDINATOR), así que se fuerza su envío para que la ficha de
      // emergencia disponga de su nombre y teléfono.
      if (!elderlyProfile && !elderlyIds.isEmpty()) {
        fullSyncUserIds.addAll(
            jdbc.query(
                """
                SELECT DISTINCT user_id FROM care_memberships
                WHERE elderly_id IN (:elderlyIds)
                  AND status = 'ACTIVE'
                  AND deleted_at IS NULL
                  AND updated_at > CAST(:since AS timestamp)
                """,
                new MapSqlParameterSource("elderlyIds", elderlyIds).addValue("since", since),
                (rs, rowNum) -> SyncTimestamps.parseUuid(rs.getObject("user_id"))));

        demotedCoordinatorElderlyIds.addAll(
            jdbc.query(
                """
                SELECT DISTINCT elderly_id FROM care_memberships
                WHERE user_id = :userId
                  AND elderly_id IN (:elderlyIds)
                  AND deleted_at IS NULL
                  AND status = 'ACTIVE'
                  AND roles NOT LIKE '%FAMILY_COORDINATOR%'
                  AND updated_at > CAST(:since AS timestamp)
                """,
                new MapSqlParameterSource("userId", userId)
                    .addValue("elderlyIds", elderlyIds)
                    .addValue("since", since),
                (rs, rowNum) -> SyncTimestamps.parseUuid(rs.getObject("elderly_id"))));
        demotedCoordinatorElderlyIds.removeAll(coordinatorElderlyIds);
      }
    }

    if (elderlyProfile) {
      // Adulto mayor: solo su propio usuario; sin otros miembros del círculo.
      userIds.clear();
      userIds.add(userId);
      fullSyncUserIds.clear();
      if (!fullSyncElderlyIds.isEmpty()) {
        fullSyncUserIds.add(userId);
      }
    } else {
      if (!elderlyIds.isEmpty()) {
        userIds.addAll(resolveRelatedUsers(elderlyIds));
      }
      if (!fullSyncElderlyIds.isEmpty()) {
        fullSyncUserIds.addAll(resolveRelatedUsers(fullSyncElderlyIds));
      }
    }

    return new SyncScope(
        elderlyIds,
        coordinatorElderlyIds,
        demotedCoordinatorElderlyIds,
        userIds,
        revokedElderlyIds,
        fullSyncElderlyIds,
        fullSyncUserIds,
        elderlyProfile,
        userId);
  }

  @SuppressWarnings("unchecked")
  private Set<UUID> resolveRelatedUsers(Set<UUID> targetElderlyIds) {
    Set<UUID> result = new HashSet<>();
    if (targetElderlyIds.isEmpty()) {
      return result;
    }
    List<Object> relatedUsers =
        entityManager
            .createNativeQuery(
                """
                SELECT user_id FROM care_memberships
                WHERE elderly_id IN (:elderlyIds)
                  AND deleted_at IS NULL
                UNION
                SELECT family_coordinator_id FROM elderlies
                WHERE id IN (:elderlyIds)
                UNION
                SELECT caregiver_id FROM caregiver_assignments
                WHERE elderly_id IN (:elderlyIds)
                """)
            .setParameter("elderlyIds", targetElderlyIds)
            .getResultList();

    for (Object id : relatedUsers) {
      if (id != null) {
        result.add(SyncTimestamps.parseUuid(id));
      }
    }
    return result;
  }

  private TableChanges pullTable(String table, LocalDateTime since, SyncScope scope) {
    if (scope.elderlyProfile() && !ELDERLY_PULL_TABLES.contains(table)) {
      return TableChanges.empty();
    }

    List<Map<String, Object>> rows = fetchRows(table, since, scope);
    TableChanges changes = TableChanges.empty();
    Set<String> deletedSet = new LinkedHashSet<>();
    Set<String> seenIds = new HashSet<>();

    for (Map<String, Object> row : rows) {
      Object deletedAt = row.get("deleted_at");
      String id = SyncTimestamps.uuidToString(row.get("id"));
      seenIds.add(id);

      if (deletedAt != null) {
        if (since != null) {
          deletedSet.add(id);
        }
        continue;
      }

      Map<String, Object> record = toWatermelonRecord(table, row, scope);
      Long createdAt = SyncTimestamps.toEpochMillisOrNull(row.get("created_at"));
      boolean isCreate =
          since == null || createdAt == null || createdAt > SyncTimestamps.toEpochMillis(since);

      if (isCreate) {
        changes.getCreated().add(record);
      } else {
        changes.getUpdated().add(record);
      }
    }

    boolean needsCircleSnapshot =
        since != null
            && ("users".equals(table)
                ? !scope.fullSyncUserIds().isEmpty()
                : !scope.fullSyncElderlyIds().isEmpty());
    if (needsCircleSnapshot) {
      Set<UUID> snapshotCoordinatorIds = new HashSet<>(scope.coordinatorElderlyIds());
      snapshotCoordinatorIds.retainAll(scope.fullSyncElderlyIds());
      SyncScope snapshotScope =
          new SyncScope(
              scope.fullSyncElderlyIds(),
              snapshotCoordinatorIds,
              Set.of(),
              scope.fullSyncUserIds(),
              Set.of(),
              Set.of(),
              Set.of(),
              scope.elderlyProfile(),
              scope.selfUserId());
      for (Map<String, Object> snapshotRow : fetchRows(table, null, snapshotScope)) {
        if (snapshotRow.get("deleted_at") != null) {
          continue;
        }
        String id = SyncTimestamps.uuidToString(snapshotRow.get("id"));
        if (seenIds.add(id)) {
          changes.getCreated().add(toWatermelonRecord(table, snapshotRow, snapshotScope));
        }
      }
    }

    if (since != null && !scope.revokedElderlyIds().isEmpty()) {
      deletedSet.addAll(fetchRevokedIds(table, scope));
    }

    if (since != null
        && "time_entries".equals(table)
        && !scope.demotedCoordinatorElderlyIds().isEmpty()) {
      deletedSet.addAll(
          jdbc.query(
              """
              SELECT id FROM time_entries
              WHERE elderly_id IN (:demotedIds)
                AND caregiver_id <> :selfUserId
              """,
              new MapSqlParameterSource("demotedIds", scope.demotedCoordinatorElderlyIds())
                  .addValue("selfUserId", scope.selfUserId()),
              (rs, rowNum) -> SyncTimestamps.uuidToString(rs.getObject("id"))));
    }

    changes.getDeleted().addAll(deletedSet);
    return changes;
  }

  private List<String> fetchRevokedIds(String table, SyncScope scope) {
    Set<UUID> revokedElderlyIds = scope.revokedElderlyIds();
    if (revokedElderlyIds.isEmpty() || "users".equals(table)) {
      return List.of();
    }
    String sql =
        switch (table) {
          case "elderlies" -> "SELECT id FROM elderlies WHERE id IN (:revokedIds)";
          case "medication_logs" ->
              """
              SELECT ml.id FROM medication_logs ml
              INNER JOIN prescriptions p ON p.id = ml.prescription_id
              WHERE p.elderly_id IN (:revokedIds)
              """;
          case "care_memberships" ->
              scope.elderlyProfile()
                  ? """
              SELECT id FROM care_memberships
              WHERE elderly_id IN (:revokedIds) AND user_id = :selfUserId
              """
                  : "SELECT id FROM care_memberships WHERE elderly_id IN (:revokedIds)";
          default -> "SELECT id FROM " + table + " WHERE elderly_id IN (:revokedIds)";
        };
    var params = new MapSqlParameterSource("revokedIds", revokedElderlyIds);
    if (scope.elderlyProfile() && "care_memberships".equals(table)) {
      params.addValue("selfUserId", scope.selfUserId());
    }
    return jdbc.query(sql, params, (rs, rowNum) -> SyncTimestamps.uuidToString(rs.getObject("id")));
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> fetchRows(String table, LocalDateTime since, SyncScope scope) {
    String sql =
        switch (table) {
          case "users" ->
              """
              SELECT id, first_name, last_name, email, phone, role, created_at, updated_at,
                     deleted_at
              FROM users
              WHERE id IN (:userIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "elderlies" ->
              """
              SELECT id, family_coordinator_id, first_name, last_name, birth_date, blood_type,
                     allergies, sip_number, pathologies, doctor_name, doctor_phone, created_at,
                     updated_at, deleted_at
              FROM elderlies
              WHERE id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "caregiver_assignments" ->
              """
              SELECT id, elderly_id, caregiver_id, status, created_at, updated_at, deleted_at
              FROM caregiver_assignments
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "care_memberships" ->
              scope.elderlyProfile()
                  ? """
              SELECT id, elderly_id, user_id, roles, status, created_at, updated_at, deleted_at
              FROM care_memberships
              WHERE elderly_id IN (:elderlyIds)
                AND user_id = :selfUserId
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """
                  : """
              SELECT id, elderly_id, user_id, roles, status, created_at, updated_at, deleted_at
              FROM care_memberships
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "care_shifts" ->
              """
              SELECT id, elderly_id, caregiver_id, assignment_type, start_date, end_date, week_days,
                     start_time, end_time, notes, created_at, updated_at, deleted_at
              FROM care_shifts
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "time_entries" ->
              scope.coordinatorElderlyIds().isEmpty()
                  ? """
              SELECT id, elderly_id, caregiver_id, clock_in_at, clock_out_at, status,
                     correction_reason, corrected_at, created_at, updated_at, deleted_at
              FROM time_entries
              WHERE elderly_id IN (:elderlyIds)
                AND caregiver_id = :selfUserId
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """
                  : """
              SELECT id, elderly_id, caregiver_id, clock_in_at, clock_out_at, status,
                     correction_reason, corrected_at, created_at, updated_at, deleted_at
              FROM time_entries
              WHERE elderly_id IN (:elderlyIds)
                AND (elderly_id IN (:coordinatorElderlyIds) OR caregiver_id = :selfUserId)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "visits" ->
              """
              SELECT id, elderly_id, title, professional, modality, visit_date, start_time,
                     end_time, location, attendee_id, notes, created_at, updated_at, deleted_at
              FROM visits
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "pantry_items" ->
              """
              SELECT id, elderly_id, name, note, quantity, unit, brand, status, added_by, bought_by,
                     bought_at, created_at, updated_at, deleted_at
              FROM pantry_items
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "medications" ->
              """
              SELECT id, elderly_id, name, active_ingredient, format, created_at, updated_at,
                     deleted_at
              FROM medications
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "prescriptions" ->
              """
              SELECT id, elderly_id, medication_id, dose_amount, dose_unit, frequency_hours,
                     intake_time, start_date, end_date, instructions, created_at, updated_at,
                     deleted_at
              FROM prescriptions
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "routines" ->
              """
              SELECT id, elderly_id, title, description, recurrence, scheduled_time, is_critical,
                     specific_dates, week_days, month_day, is_end_of_month, start_date, end_date,
                     created_at, updated_at, deleted_at
              FROM routines
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "daily_tasks" ->
              """
              SELECT id, elderly_id, routine_id, caregiver_id, title, scheduled_date, status,
                     completed_at, notes, created_at, updated_at, deleted_at
              FROM daily_tasks
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "medication_logs" ->
              """
              SELECT ml.id, ml.prescription_id, ml.caregiver_id, ml.scheduled_time, ml.administered_at,
                     ml.status, ml.exception_reason, ml.created_at, ml.updated_at, ml.deleted_at
              FROM medication_logs ml
              INNER JOIN prescriptions p ON p.id = ml.prescription_id
              WHERE p.elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR ml.updated_at > CAST(:since AS timestamp))
              """;
          case "incidents" ->
              """
              SELECT id, elderly_id, caregiver_id, severity, type, description, occurred_at,
                     requires_medical_attention, created_at, updated_at, deleted_at
              FROM incidents
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "custom_vital_types" ->
              """
              SELECT id, elderly_id, caregiver_id, name, unit, created_at, updated_at, deleted_at
              FROM custom_vital_types
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "vital_signs" ->
              """
              SELECT id, elderly_id, caregiver_id, type, value_primary, value_secondary, unit,
                     measured_at, custom_vital_type_id, custom_name, created_at, updated_at,
                     deleted_at
              FROM vital_signs
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "logbook_attachments" ->
              """
              SELECT id, elderly_id, caregiver_id, entry_type, entry_id, file_name, mime_type,
                     file_size, file_url, url_type, upload_status, created_at, updated_at,
                     deleted_at
              FROM logbook_attachments
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "handover_audios" ->
              """
              SELECT id, elderly_id, caregiver_id, audio_url, url_type, processing_status,
                     transcription_text, summary_text, extracted_tags, recorded_at, created_at,
                     updated_at, deleted_at
              FROM handover_audios
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "handover_extractions" ->
              """
              SELECT id, handover_audio_id, elderly_id, type, status, payload_json,
                     matched_entity_id, duplicate_of_id, source_excerpt, confidence,
                     created_at, updated_at, deleted_at
              FROM handover_extractions
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "prescription_scans" ->
              """
              SELECT id, elderly_id, coordinator_id, image_url, url_type, processing_status,
                     failure_code, failure_message, scanned_at, created_at, updated_at, deleted_at
              FROM prescription_scans
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "prescription_scan_items" ->
              """
              SELECT id, prescription_scan_id, elderly_id, status, payload_json,
                     matched_medication_id, matched_prescription_id, duplicate_of_id, confidence,
                     created_at, updated_at, deleted_at
              FROM prescription_scan_items
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "log_entries" ->
              """
              SELECT id, elderly_id, caregiver_id, category, notes, raw_audio_transcript, recorded_at,
                     created_at, updated_at, deleted_at
              FROM log_entries
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "care_alerts" ->
              """
              SELECT id, elderly_id, type, priority, title, body, reason, caregiver_id,
                     caregiver_display_name, event_at, received_at, connectivity_uncertain,
                     source_table, source_id, dedupe_key, created_at, updated_at, deleted_at
              FROM care_alerts
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "family_messages" ->
              """
              SELECT id, elderly_id, sender_id, body, content_type, media_url, media_url_type,
                     created_at, updated_at, deleted_at
              FROM (
                SELECT id, elderly_id, sender_id, body, content_type, media_url, media_url_type,
                       created_at, updated_at, deleted_at,
                       ROW_NUMBER() OVER (
                         PARTITION BY elderly_id
                         ORDER BY created_at DESC, id DESC
                       ) AS rn
                FROM family_messages
                WHERE elderly_id IN (:elderlyIds)
                  AND deleted_at IS NULL
              ) live
              WHERE live.rn <= :historyLimit
                AND (CAST(:since AS timestamp) IS NULL OR live.updated_at > CAST(:since AS timestamp))
              UNION ALL
              SELECT id, elderly_id, sender_id, body, content_type, media_url, media_url_type,
                     created_at, updated_at, deleted_at
              FROM family_messages
              WHERE elderly_id IN (:elderlyIds)
                AND deleted_at IS NOT NULL
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          case "family_message_reads" ->
              """
              SELECT id, message_id, user_id, elderly_id, read_at, created_at, updated_at, deleted_at
              FROM family_message_reads
              WHERE elderly_id IN (:elderlyIds)
                AND (CAST(:since AS timestamp) IS NULL OR updated_at > CAST(:since AS timestamp))
              """;
          default -> throw new IllegalArgumentException("Unknown sync table: " + table);
        };

    if (!"users".equals(table) && scope.elderlyIds().isEmpty()) {
      return List.of();
    }
    if ("users".equals(table) && scope.userIds().isEmpty()) {
      return List.of();
    }

    // Bind LocalDateTime directly with JDBC 4.2. Hibernate's native Timestamp conversion
    // applies jdbc.time_zone and can shift these UTC wall-clock columns a second time.
    var parameters = new MapSqlParameterSource("since", since);

    if ("users".equals(table)) {
      parameters.addValue("userIds", scope.userIds());
    } else {
      parameters.addValue("elderlyIds", scope.elderlyIds());
    }
    if ("family_messages".equals(table)) {
      parameters.addValue("historyLimit", FamilyChatService.HISTORY_LIMIT);
    }
    if (scope.elderlyProfile() && "care_memberships".equals(table)) {
      parameters.addValue("selfUserId", scope.selfUserId());
    }
    if ("time_entries".equals(table)) {
      parameters.addValue("selfUserId", scope.selfUserId());
      if (!scope.coordinatorElderlyIds().isEmpty()) {
        parameters.addValue("coordinatorElderlyIds", scope.coordinatorElderlyIds());
      }
    }

    List<String> columns = columnsFor(table);
    return jdbc.query(
        sql,
        parameters,
        (result, rowNumber) -> {
          Map<String, Object> row = new HashMap<>();
          for (String column : columns) row.put(column, result.getObject(column));
          return row;
        });
  }

  private List<String> columnsFor(String table) {
    return switch (table) {
      case "users" ->
          List.of(
              "id",
              "first_name",
              "last_name",
              "email",
              "phone",
              "role",
              "created_at",
              "updated_at",
              "deleted_at");
      case "elderlies" ->
          List.of(
              "id",
              "family_coordinator_id",
              "first_name",
              "last_name",
              "birth_date",
              "blood_type",
              "allergies",
              "sip_number",
              "pathologies",
              "doctor_name",
              "doctor_phone",
              "created_at",
              "updated_at",
              "deleted_at");
      case "caregiver_assignments" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "status",
              "created_at",
              "updated_at",
              "deleted_at");
      case "care_memberships" ->
          List.of(
              "id",
              "elderly_id",
              "user_id",
              "roles",
              "status",
              "created_at",
              "updated_at",
              "deleted_at");
      case "care_shifts" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "assignment_type",
              "start_date",
              "end_date",
              "week_days",
              "start_time",
              "end_time",
              "notes",
              "created_at",
              "updated_at",
              "deleted_at");
      case "time_entries" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "clock_in_at",
              "clock_out_at",
              "status",
              "correction_reason",
              "corrected_at",
              "created_at",
              "updated_at",
              "deleted_at");
      case "visits" ->
          List.of(
              "id",
              "elderly_id",
              "title",
              "professional",
              "modality",
              "visit_date",
              "start_time",
              "end_time",
              "location",
              "attendee_id",
              "notes",
              "created_at",
              "updated_at",
              "deleted_at");
      case "pantry_items" ->
          List.of(
              "id",
              "elderly_id",
              "name",
              "note",
              "quantity",
              "unit",
              "brand",
              "status",
              "added_by",
              "bought_by",
              "bought_at",
              "created_at",
              "updated_at",
              "deleted_at");
      case "medications" ->
          List.of(
              "id",
              "elderly_id",
              "name",
              "active_ingredient",
              "format",
              "created_at",
              "updated_at",
              "deleted_at");
      case "prescriptions" ->
          List.of(
              "id",
              "elderly_id",
              "medication_id",
              "dose_amount",
              "dose_unit",
              "frequency_hours",
              "intake_time",
              "start_date",
              "end_date",
              "instructions",
              "created_at",
              "updated_at",
              "deleted_at");
      case "routines" ->
          List.of(
              "id",
              "elderly_id",
              "title",
              "description",
              "recurrence",
              "scheduled_time",
              "is_critical",
              "specific_dates",
              "week_days",
              "month_day",
              "is_end_of_month",
              "start_date",
              "end_date",
              "created_at",
              "updated_at",
              "deleted_at");
      case "daily_tasks" ->
          List.of(
              "id",
              "elderly_id",
              "routine_id",
              "caregiver_id",
              "title",
              "scheduled_date",
              "status",
              "completed_at",
              "notes",
              "created_at",
              "updated_at",
              "deleted_at");
      case "medication_logs" ->
          List.of(
              "id",
              "prescription_id",
              "caregiver_id",
              "scheduled_time",
              "administered_at",
              "status",
              "exception_reason",
              "created_at",
              "updated_at",
              "deleted_at");
      case "incidents" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "severity",
              "type",
              "description",
              "occurred_at",
              "requires_medical_attention",
              "created_at",
              "updated_at",
              "deleted_at");
      case "custom_vital_types" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "name",
              "unit",
              "created_at",
              "updated_at",
              "deleted_at");
      case "vital_signs" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "type",
              "value_primary",
              "value_secondary",
              "unit",
              "measured_at",
              "custom_vital_type_id",
              "custom_name",
              "created_at",
              "updated_at",
              "deleted_at");
      case "logbook_attachments" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "entry_type",
              "entry_id",
              "file_name",
              "mime_type",
              "file_size",
              "file_url",
              "url_type",
              "upload_status",
              "created_at",
              "updated_at",
              "deleted_at");
      case "handover_audios" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "audio_url",
              "url_type",
              "processing_status",
              "transcription_text",
              "summary_text",
              "extracted_tags",
              "recorded_at",
              "created_at",
              "updated_at",
              "deleted_at");
      case "handover_extractions" ->
          List.of(
              "id",
              "handover_audio_id",
              "elderly_id",
              "type",
              "status",
              "payload_json",
              "matched_entity_id",
              "duplicate_of_id",
              "source_excerpt",
              "confidence",
              "created_at",
              "updated_at",
              "deleted_at");
      case "prescription_scans" ->
          List.of(
              "id",
              "elderly_id",
              "coordinator_id",
              "image_url",
              "url_type",
              "processing_status",
              "failure_code",
              "failure_message",
              "scanned_at",
              "created_at",
              "updated_at",
              "deleted_at");
      case "prescription_scan_items" ->
          List.of(
              "id",
              "prescription_scan_id",
              "elderly_id",
              "status",
              "payload_json",
              "matched_medication_id",
              "matched_prescription_id",
              "duplicate_of_id",
              "confidence",
              "created_at",
              "updated_at",
              "deleted_at");
      case "log_entries" ->
          List.of(
              "id",
              "elderly_id",
              "caregiver_id",
              "category",
              "notes",
              "raw_audio_transcript",
              "recorded_at",
              "created_at",
              "updated_at",
              "deleted_at");
      case "care_alerts" ->
          List.of(
              "id",
              "elderly_id",
              "type",
              "priority",
              "title",
              "body",
              "reason",
              "caregiver_id",
              "caregiver_display_name",
              "event_at",
              "received_at",
              "connectivity_uncertain",
              "source_table",
              "source_id",
              "dedupe_key",
              "created_at",
              "updated_at",
              "deleted_at");
      case "family_messages" ->
          List.of(
              "id",
              "elderly_id",
              "sender_id",
              "body",
              "content_type",
              "media_url",
              "media_url_type",
              "created_at",
              "updated_at",
              "deleted_at");
      case "family_message_reads" ->
          List.of(
              "id",
              "message_id",
              "user_id",
              "elderly_id",
              "read_at",
              "created_at",
              "updated_at",
              "deleted_at");
      default -> List.of();
    };
  }

  private Map<String, Object> toWatermelonRecord(
      String table, Map<String, Object> row, SyncScope scope) {
    Map<String, Object> record = new LinkedHashMap<>();
    record.put("id", SyncTimestamps.uuidToString(row.get("id")));
    record.put("created_at", SyncTimestamps.toEpochMillisOrNull(row.get("created_at")));
    record.put("updated_at", SyncTimestamps.toEpochMillisOrNull(row.get("updated_at")));

    switch (table) {
      case "users" -> {
        record.put("first_name", row.get("first_name"));
        record.put("last_name", row.get("last_name"));
        record.put("role", row.get("role"));
        if (!scope.elderlyProfile()) {
          record.put("email", row.get("email"));
          record.put("phone", row.get("phone"));
        }
      }
      case "elderlies" -> {
        record.put("first_name", row.get("first_name"));
        record.put("last_name", row.get("last_name"));
        record.put("birth_date", SyncTimestamps.toIsoDate(row.get("birth_date")));
        record.put("blood_type", row.get("blood_type"));
        record.put("allergies", row.get("allergies"));
        if (!scope.elderlyProfile()) {
          record.put(
              "family_coordinator_id",
              SyncTimestamps.uuidToString(row.get("family_coordinator_id")));
          record.put("sip_number", row.get("sip_number"));
          record.put("pathologies", row.get("pathologies"));
          record.put("doctor_name", row.get("doctor_name"));
          record.put("doctor_phone", row.get("doctor_phone"));
        }
      }
      case "caregiver_assignments" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("status", row.get("status"));
      }
      case "care_memberships" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("user_id", SyncTimestamps.uuidToString(row.get("user_id")));
        record.put("roles", row.get("roles"));
        record.put("status", row.get("status"));
      }
      case "care_shifts" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("assignment_type", row.get("assignment_type"));
        record.put("start_date", SyncTimestamps.toIsoDate(row.get("start_date")));
        record.put("end_date", SyncTimestamps.toIsoDate(row.get("end_date")));
        record.put("week_days", row.get("week_days"));
        record.put("start_time", CareShiftFields.formatHhMm(toLocalTime(row.get("start_time"))));
        record.put("end_time", CareShiftFields.formatHhMm(toLocalTime(row.get("end_time"))));
        record.put("notes", row.get("notes"));
      }
      case "time_entries" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("clock_in_at", SyncTimestamps.toEpochMillisOrNull(row.get("clock_in_at")));
        record.put("clock_out_at", SyncTimestamps.toEpochMillisOrNull(row.get("clock_out_at")));
        record.put("status", row.get("status"));
        record.put("correction_reason", row.get("correction_reason"));
        record.put("corrected_at", SyncTimestamps.toEpochMillisOrNull(row.get("corrected_at")));
      }
      case "visits" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("title", row.get("title"));
        record.put("professional", row.get("professional"));
        record.put("visit_date", SyncTimestamps.toIsoDate(row.get("visit_date")));
        record.put("start_time", CareShiftFields.formatHhMm(toLocalTime(row.get("start_time"))));
        if (!scope.elderlyProfile()) {
          record.put("modality", row.get("modality"));
          record.put("end_time", CareShiftFields.formatHhMm(toLocalTime(row.get("end_time"))));
          record.put("location", row.get("location"));
          record.put("attendee_id", SyncTimestamps.uuidToString(row.get("attendee_id")));
          record.put("notes", row.get("notes"));
        }
      }
      case "pantry_items" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("name", row.get("name"));
        record.put("note", row.get("note"));
        record.put("quantity", row.get("quantity"));
        record.put("unit", row.get("unit"));
        record.put("brand", row.get("brand"));
        record.put("status", row.get("status"));
        record.put("added_by", SyncTimestamps.uuidToString(row.get("added_by")));
        record.put("bought_by", SyncTimestamps.uuidToString(row.get("bought_by")));
        record.put("bought_at", SyncTimestamps.toEpochMillisOrNull(row.get("bought_at")));
      }
      case "medications" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("name", row.get("name"));
        record.put("active_ingredient", row.get("active_ingredient"));
        record.put("format", row.get("format"));
      }
      case "prescriptions" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("medication_id", SyncTimestamps.uuidToString(row.get("medication_id")));
        record.put("dose_amount", row.get("dose_amount"));
        record.put("dose_unit", row.get("dose_unit"));
        record.put("frequency_hours", row.get("frequency_hours"));
        record.put("intake_time", SyncTimestamps.toIsoTime(row.get("intake_time")));
        record.put("start_date", SyncTimestamps.toIsoDate(row.get("start_date")));
        record.put("end_date", SyncTimestamps.toIsoDate(row.get("end_date")));
        record.put("instructions", row.get("instructions"));
      }
      case "routines" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("title", row.get("title"));
        record.put("description", row.get("description"));
        record.put("recurrence", row.get("recurrence"));
        record.put("scheduled_time", SyncTimestamps.toIsoTime(row.get("scheduled_time")));
        record.put(
            "is_critical", row.get("is_critical") == null ? Boolean.FALSE : row.get("is_critical"));
        record.put("specific_dates", row.get("specific_dates"));
        record.put("week_days", row.get("week_days"));
        record.put("month_day", row.get("month_day"));
        record.put("is_end_of_month", row.get("is_end_of_month"));
        record.put("start_date", SyncTimestamps.toIsoDate(row.get("start_date")));
        record.put("end_date", SyncTimestamps.toIsoDate(row.get("end_date")));
      }
      case "daily_tasks" -> {
        record.put("title", row.get("title"));
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("routine_id", SyncTimestamps.uuidToString(row.get("routine_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("title", row.get("title"));
        record.put("scheduled_date", SyncTimestamps.toIsoDate(row.get("scheduled_date")));
        record.put("status", row.get("status"));
        record.put("completed_at", SyncTimestamps.toEpochMillisOrNull(row.get("completed_at")));
        record.put("notes", row.get("notes"));
      }
      case "medication_logs" -> {
        record.put("prescription_id", SyncTimestamps.uuidToString(row.get("prescription_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("scheduled_time", SyncTimestamps.toEpochMillisOrNull(row.get("scheduled_time")));
        record.put(
            "administered_at", SyncTimestamps.toEpochMillisOrNull(row.get("administered_at")));
        record.put("status", row.get("status"));
        if (!scope.elderlyProfile()) {
          record.put("exception_reason", row.get("exception_reason"));
        }
      }
      case "incidents" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("severity", row.get("severity"));
        record.put("type", row.get("type"));
        record.put("description", row.get("description"));
        record.put("occurred_at", SyncTimestamps.toEpochMillisOrNull(row.get("occurred_at")));
        record.put("requires_medical_attention", row.get("requires_medical_attention"));
      }
      case "custom_vital_types" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("name", row.get("name"));
        record.put("unit", row.get("unit") != null ? row.get("unit") : "");
      }
      case "vital_signs" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("type", row.get("type"));
        record.put("value_primary", row.get("value_primary"));
        record.put("value_secondary", row.get("value_secondary"));
        record.put("unit", row.get("unit"));
        record.put("measured_at", SyncTimestamps.toEpochMillisOrNull(row.get("measured_at")));
        record.put(
            "custom_vital_type_id", SyncTimestamps.uuidToString(row.get("custom_vital_type_id")));
        record.put("custom_name", row.get("custom_name"));
      }
      case "logbook_attachments" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("entry_type", row.get("entry_type"));
        record.put("entry_id", SyncTimestamps.uuidToString(row.get("entry_id")));
        record.put("file_name", row.get("file_name"));
        record.put("mime_type", row.get("mime_type"));
        record.put("file_size", row.get("file_size"));
        // Clients receive a signed delivery URL; DB keeps the stable Cloudinary ref.
        Object storedFileUrl = row.get("file_url");
        record.put(
            "file_url",
            storedFileUrl == null
                ? null
                : cloudinaryStorageService.toDeliveryUrlOrPassthrough(storedFileUrl.toString()));
        record.put("url_type", row.get("url_type"));
        record.put("upload_status", row.get("upload_status"));
      }
      case "handover_audios" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        // Clients receive a signed delivery URL; DB keeps the stable Cloudinary ref.
        Object storedUrl = row.get("audio_url");
        record.put(
            "audio_url",
            storedUrl == null
                ? null
                : cloudinaryStorageService.toDeliveryUrlOrPassthrough(storedUrl.toString()));
        record.put("url_type", row.get("url_type"));
        record.put("processing_status", row.get("processing_status"));
        record.put("transcription_text", row.get("transcription_text"));
        record.put("summary_text", row.get("summary_text"));
        record.put("extracted_tags", row.get("extracted_tags"));
        record.put("recorded_at", SyncTimestamps.toEpochMillisOrNull(row.get("recorded_at")));
      }
      case "handover_extractions" -> {
        record.put("handover_audio_id", SyncTimestamps.uuidToString(row.get("handover_audio_id")));
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("type", row.get("type"));
        record.put("status", row.get("status"));
        record.put("payload_json", row.get("payload_json"));
        record.put("matched_entity_id", SyncTimestamps.uuidToString(row.get("matched_entity_id")));
        record.put("duplicate_of_id", SyncTimestamps.uuidToString(row.get("duplicate_of_id")));
        record.put("source_excerpt", row.get("source_excerpt"));
        record.put("confidence", row.get("confidence"));
      }
      case "prescription_scans" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("coordinator_id", SyncTimestamps.uuidToString(row.get("coordinator_id")));
        Object storedUrl = row.get("image_url");
        record.put(
            "image_url",
            storedUrl == null
                ? null
                : cloudinaryStorageService.toDeliveryUrlOrPassthrough(storedUrl.toString()));
        record.put("url_type", row.get("url_type"));
        record.put("processing_status", row.get("processing_status"));
        record.put("failure_code", row.get("failure_code"));
        record.put("failure_message", row.get("failure_message"));
        record.put("scanned_at", SyncTimestamps.toEpochMillisOrNull(row.get("scanned_at")));
      }
      case "prescription_scan_items" -> {
        record.put(
            "prescription_scan_id", SyncTimestamps.uuidToString(row.get("prescription_scan_id")));
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("status", row.get("status"));
        record.put("payload_json", row.get("payload_json"));
        record.put(
            "matched_medication_id", SyncTimestamps.uuidToString(row.get("matched_medication_id")));
        record.put(
            "matched_prescription_id",
            SyncTimestamps.uuidToString(row.get("matched_prescription_id")));
        record.put("duplicate_of_id", SyncTimestamps.uuidToString(row.get("duplicate_of_id")));
        record.put("confidence", row.get("confidence"));
      }
      case "log_entries" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("category", row.get("category"));
        record.put("notes", row.get("notes"));
        record.put("raw_audio_transcript", row.get("raw_audio_transcript"));
        record.put("recorded_at", SyncTimestamps.toEpochMillisOrNull(row.get("recorded_at")));
      }
      case "care_alerts" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("type", row.get("type"));
        record.put("priority", row.get("priority"));
        record.put("title", row.get("title"));
        record.put("body", row.get("body"));
        record.put("reason", row.get("reason"));
        record.put("caregiver_id", SyncTimestamps.uuidToString(row.get("caregiver_id")));
        record.put("caregiver_display_name", row.get("caregiver_display_name"));
        record.put("event_at", SyncTimestamps.toEpochMillisOrNull(row.get("event_at")));
        record.put("received_at", SyncTimestamps.toEpochMillisOrNull(row.get("received_at")));
        record.put(
            "connectivity_uncertain",
            row.get("connectivity_uncertain") == null
                ? Boolean.FALSE
                : row.get("connectivity_uncertain"));
        record.put("source_table", row.get("source_table"));
        record.put("source_id", SyncTimestamps.uuidToString(row.get("source_id")));
        record.put("dedupe_key", row.get("dedupe_key"));
      }
      case "family_messages" -> {
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("sender_id", SyncTimestamps.uuidToString(row.get("sender_id")));
        record.put("body", row.get("body"));
        record.put("content_type", row.get("content_type"));
        // Clients receive a signed delivery URL; DB keeps the stable Cloudinary ref.
        Object storedMediaUrl = row.get("media_url");
        record.put(
            "media_url",
            storedMediaUrl == null
                ? null
                : cloudinaryStorageService.toDeliveryUrlOrPassthrough(storedMediaUrl.toString()));
        record.put("media_url_type", row.get("media_url_type"));
      }
      case "family_message_reads" -> {
        record.put("message_id", SyncTimestamps.uuidToString(row.get("message_id")));
        record.put("user_id", SyncTimestamps.uuidToString(row.get("user_id")));
        record.put("elderly_id", SyncTimestamps.uuidToString(row.get("elderly_id")));
        record.put("read_at", SyncTimestamps.toEpochMillisOrNull(row.get("read_at")));
      }
      default -> {}
    }

    return record;
  }

  private void applyTimeEntriesOrdered(
      TableChanges tableChanges, Set<String> noopRecordIds, UUID actorId) {
    List<Map<String, Object>> closingOrClosed = new ArrayList<>();
    List<Map<String, Object>> opening = new ArrayList<>();
    for (List<Map<String, Object>> list :
        List.of(
            tableChanges.getUpdated() == null
                ? List.<Map<String, Object>>of()
                : tableChanges.getUpdated(),
            tableChanges.getCreated() == null
                ? List.<Map<String, Object>>of()
                : tableChanges.getCreated())) {
      for (Map<String, Object> record : list) {
        if (TimeEntryFields.parseStatus(record.get("status")) == TimeEntryStatus.OPEN) {
          opening.add(record);
        } else {
          closingOrClosed.add(record);
        }
      }
    }
    applyCreatesAndUpdates("time_entries", closingOrClosed, noopRecordIds, actorId);
    if (!closingOrClosed.isEmpty() && !opening.isEmpty()) {
      entityManager.flush();
    }
    applyCreatesAndUpdates("time_entries", opening, noopRecordIds, actorId);
  }

  private void applyCreatesAndUpdates(
      String table, List<Map<String, Object>> records, Set<String> noopRecordIds, UUID actorId) {
    if (records == null || records.isEmpty()) {
      return;
    }

    for (Map<String, Object> record : records) {
      if (("medication_logs".equals(table) || "time_entries".equals(table))
          && noopRecordIds.contains(Objects.toString(record.get("id"), ""))) {
        continue;
      }
      upsertRecord(table, record, actorId);
    }
  }

  private void applyDeletes(String table, List<String> deletedIds) {
    if (deletedIds == null || deletedIds.isEmpty()) {
      return;
    }

    for (String id : deletedIds) {
      softDelete(table, SyncTimestamps.parseUuid(id));
    }
  }

  private void softDelete(String table, UUID id) {
    if (id == null) {
      return;
    }

    if ("family_messages".equals(table)) {
      familyChatService.destroyMediaBestEffort(id);
    }

    if ("logbook_attachments".equals(table)) {
      logbookAttachmentService.destroyAssetBestEffort(id);
    }

    if ("incidents".equals(table) || "vital_signs".equals(table)) {
      AttachmentEntryType entryType =
          "incidents".equals(table) ? AttachmentEntryType.INCIDENT : AttachmentEntryType.VITAL_SIGN;
      logbookAttachmentService.destroyAssetsForParentBestEffort(entryType, id);
      entityManager
          .createNativeQuery(
              """
              UPDATE logbook_attachments
              SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
              WHERE entry_type = :entryType AND entry_id = :id AND deleted_at IS NULL
              """)
          .setParameter("entryType", entryType.name())
          .setParameter("id", id)
          .executeUpdate();
    }

    if ("prescription_scans".equals(table)) {
      prescriptionScanService.destroyImageBestEffort(id);
      entityManager
          .createNativeQuery(
              """
              UPDATE prescription_scan_items
              SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
              WHERE prescription_scan_id = :id AND deleted_at IS NULL
              """)
          .setParameter("id", id)
          .executeUpdate();
    }

    if ("care_memberships".equals(table)) {
      entityManager.flush();
      var rows =
          jdbc.queryForList(
              "SELECT elderly_id, user_id FROM care_memberships WHERE id = :id AND deleted_at IS NULL",
              Map.of("id", id));
      jdbc.update(
          "UPDATE care_memberships SET status = 'REVOKED', deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = :id AND deleted_at IS NULL",
          Map.of("id", id));
      if (!rows.isEmpty()) {
        UUID elderlyId = SyncTimestamps.parseUuid(rows.getFirst().get("elderly_id"));
        UUID userId = SyncTimestamps.parseUuid(rows.getFirst().get("user_id"));
        syncLegacyTablesFromMembership(elderlyId, userId, Set.of(), MembershipStatus.REVOKED);
      }
      return;
    }

    entityManager
        .createNativeQuery(
            "UPDATE "
                + table
                + " SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = :id AND deleted_at IS NULL")
        .setParameter("id", id)
        .executeUpdate();
  }

  private void upsertRecord(String table, Map<String, Object> record, UUID actorId) {
    UUID id = SyncTimestamps.parseUuid(record.get("id"));
    if (id == null) {
      return;
    }

    switch (table) {
      case "users" -> upsertUser(id, record);
      case "elderlies" -> upsertElderly(id, record);
      case "caregiver_assignments" -> upsertAssignment(id, record);
      case "care_memberships" -> upsertCareMembership(id, record);
      case "care_shifts" -> upsertCareShift(id, record);
      case "time_entries" -> upsertTimeEntry(id, record);
      case "visits" -> upsertVisit(id, record);
      case "pantry_items" -> upsertPantryItem(id, record, actorId);
      case "medications" -> upsertMedication(id, record);
      case "prescriptions" -> upsertPrescription(id, record);
      case "routines" -> upsertRoutine(id, record);
      case "daily_tasks" -> upsertDailyTask(id, record);
      case "medication_logs" -> upsertMedicationLog(id, record);
      case "incidents" -> upsertIncident(id, record);
      case "custom_vital_types" -> upsertCustomVitalType(id, record);
      case "vital_signs" -> upsertVitalSign(id, record);
      case "logbook_attachments" -> upsertLogbookAttachment(id, record);
      case "handover_audios" -> upsertHandoverAudio(id, record);
      case "handover_extractions" -> upsertHandoverExtraction(id, record);
      case "prescription_scans" -> upsertPrescriptionScan(id, record);
      case "prescription_scan_items" -> upsertPrescriptionScanItem(id, record);
      case "log_entries" -> upsertLogEntry(id, record);
      case "family_messages" -> upsertFamilyMessage(id, record);
      case "family_message_reads" -> upsertFamilyMessageRead(id, record);
      default -> {}
    }
  }

  private void upsertUser(UUID id, Map<String, Object> record) {
    User existing = entityManager.find(User.class, id);

    User user = existing != null ? existing : new User();
    if (existing == null) {
      user.setId(id);
      // Password is never synced; placeholder for client-created edge cases.
      user.setPasswordHash(
          record.containsKey("password_hash")
              ? String.valueOf(record.get("password_hash"))
              : "synced-without-password");
    }

    user.setFirstName(asString(record.get("first_name")));
    user.setLastName(asString(record.get("last_name")));
    user.setEmail(asString(record.get("email")));
    // Solo si el registro trae la columna: un cliente antiguo no debe borrar el teléfono.
    if (record.containsKey("phone")) {
      user.setPhone(asString(record.get("phone")));
    }
    if (record.get("role") != null) {
      user.setRole(Role.valueOf(record.get("role").toString()));
    }
    user.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(user);
    }
  }

  private void upsertElderly(UUID id, Map<String, Object> record) {
    Elderly existing = entityManager.find(Elderly.class, id);

    Elderly elderly = existing != null ? existing : new Elderly();
    if (existing == null) {
      elderly.setId(id);
    }

    UUID coordinatorId = SyncTimestamps.parseUuid(record.get("family_coordinator_id"));
    elderly.setFamilyCoordinator(entityManager.getReference(User.class, coordinatorId));
    elderly.setFirstName(asString(record.get("first_name")));
    elderly.setLastName(asString(record.get("last_name")));
    elderly.setBirthDate(SyncTimestamps.parseDate(record.get("birth_date")));
    elderly.setBloodType(asString(record.get("blood_type")));
    elderly.setAllergies(asString(record.get("allergies")));
    // Columnas de la ficha de emergencia: solo si vienen en el registro, para que un cliente
    // antiguo (sin estas columnas) no las borre.
    if (record.containsKey("sip_number")) {
      elderly.setSipNumber(asString(record.get("sip_number")));
    }
    if (record.containsKey("pathologies")) {
      elderly.setPathologies(asString(record.get("pathologies")));
    }
    if (record.containsKey("doctor_name")) {
      elderly.setDoctorName(asString(record.get("doctor_name")));
    }
    if (record.containsKey("doctor_phone")) {
      elderly.setDoctorPhone(asString(record.get("doctor_phone")));
    }
    elderly.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(elderly);
    }
  }

  private void upsertAssignment(UUID id, Map<String, Object> record) {
    CaregiverAssignment existing = entityManager.find(CaregiverAssignment.class, id);

    CaregiverAssignment assignment = existing != null ? existing : new CaregiverAssignment();
    if (existing == null) {
      assignment.setId(id);
    }

    assignment.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    assignment.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    assignment.setStatus(AssignmentStatus.valueOf(record.get("status").toString()));
    assignment.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(assignment);
    }
  }

  private void upsertCareMembership(UUID id, Map<String, Object> record) {
    entityManager.flush();
    UUID elderlyId = SyncTimestamps.parseUuid(record.get("elderly_id"));
    UUID userId = SyncTimestamps.parseUuid(record.get("user_id"));
    MembershipStatus status =
        MembershipStatus.valueOf(asString(record.get("status")).trim().toUpperCase());
    Set<Role> parsedRoles = CareMembership.parseRoles(asString(record.get("roles")));
    String serializedRoles = CareMembership.serializeRoles(parsedRoles);

    var params =
        new MapSqlParameterSource()
            .addValue("id", id)
            .addValue("elderlyId", elderlyId)
            .addValue("userId", userId)
            .addValue("roles", serializedRoles)
            .addValue("status", status.name());

    int updatedById =
        jdbc.update(
            """
            UPDATE care_memberships
            SET elderly_id = :elderlyId,
                user_id = :userId,
                roles = :roles,
                status = :status,
                deleted_at = NULL,
                updated_at = CURRENT_TIMESTAMP
            WHERE id = :id
            """,
            params);

    if (updatedById == 0) {
      jdbc.update(
          """
          INSERT INTO care_memberships (id, elderly_id, user_id, roles, status, created_at, updated_at, deleted_at)
          VALUES (:id, :elderlyId, :userId, :roles, :status, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL)
          ON CONFLICT (elderly_id, user_id) DO UPDATE
            SET roles = EXCLUDED.roles,
                status = EXCLUDED.status,
                deleted_at = NULL,
                updated_at = CURRENT_TIMESTAMP
          """,
          params);
    }

    syncLegacyTablesFromMembership(elderlyId, userId, parsedRoles, status);
  }

  private void syncLegacyTablesFromMembership(
      UUID elderlyId, UUID userId, Set<Role> parsedRoles, MembershipStatus status) {
    if (elderlyId == null || userId == null) {
      return;
    }

    boolean activeCaregiver =
        status == MembershipStatus.ACTIVE && parsedRoles.contains(Role.CAREGIVER);
    var assignmentParams =
        new MapSqlParameterSource().addValue("elderlyId", elderlyId).addValue("userId", userId);

    if (activeCaregiver) {
      int updatedAssignments =
          jdbc.update(
              """
              UPDATE caregiver_assignments
              SET status = 'ACTIVE',
                  deleted_at = NULL,
                  updated_at = CURRENT_TIMESTAMP
              WHERE elderly_id = :elderlyId AND caregiver_id = :userId
              """,
              assignmentParams);
      if (updatedAssignments == 0) {
        jdbc.update(
            """
            INSERT INTO caregiver_assignments (id, elderly_id, caregiver_id, status, created_at, updated_at, deleted_at)
            VALUES (:id, :elderlyId, :userId, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL)
            """,
            assignmentParams.addValue("id", UUID.randomUUID()));
      }
    } else {
      jdbc.update(
          """
          UPDATE caregiver_assignments
          SET status = 'INACTIVE',
              updated_at = CURRENT_TIMESTAMP
          WHERE elderly_id = :elderlyId
            AND caregiver_id = :userId
            AND deleted_at IS NULL
            AND status <> 'INACTIVE'
          """,
          assignmentParams);
    }

    boolean activeCoordinator =
        status == MembershipStatus.ACTIVE && parsedRoles.contains(Role.FAMILY_COORDINATOR);
    if (!activeCoordinator) {
      List<UUID> remainingCoordinators =
          jdbc.query(
              """
              SELECT user_id FROM care_memberships
              WHERE elderly_id = :elderlyId
                AND status = 'ACTIVE'
                AND deleted_at IS NULL
                AND roles LIKE '%FAMILY_COORDINATOR%'
              ORDER BY created_at ASC
              LIMIT 1
              """,
              new MapSqlParameterSource("elderlyId", elderlyId),
              (rs, rowNum) -> SyncTimestamps.parseUuid(rs.getObject("user_id")));
      if (!remainingCoordinators.isEmpty()) {
        jdbc.update(
            """
            UPDATE elderlies
            SET family_coordinator_id = :nextCoordinator,
                updated_at = CURRENT_TIMESTAMP
            WHERE id = :elderlyId
              AND family_coordinator_id = :formerCoordinator
            """,
            new MapSqlParameterSource()
                .addValue("elderlyId", elderlyId)
                .addValue("formerCoordinator", userId)
                .addValue("nextCoordinator", remainingCoordinators.getFirst()));
      }
    }
  }

  private void upsertCareShift(UUID id, Map<String, Object> record) {
    CareShiftFields.validate(record);

    CareShift existing = entityManager.find(CareShift.class, id);
    CareShift shift = existing != null ? existing : new CareShift();
    if (existing == null) {
      shift.setId(id);
    } else {
      UUID incomingElderly = SyncTimestamps.parseUuid(record.get("elderly_id"));
      if (incomingElderly != null
          && existing.getElderly() != null
          && !incomingElderly.equals(existing.getElderly().getId())) {
        throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.BAD_REQUEST,
            "No se puede cambiar elderly_id de un turno.");
      }
    }

    CareShiftAssignmentType type = CareShiftFields.parseType(record.get("assignment_type"));
    shift.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    shift.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    shift.setAssignmentType(type);
    shift.setStartDate(CareShiftFields.requireDate(record.get("start_date"), "start_date"));
    shift.setEndDate(CareShiftFields.optionalDate(record.get("end_date"), "end_date"));
    String weekDays = CareShiftFields.optionalString(record.get("week_days"));
    shift.setWeekDays(weekDays == null ? null : CareShiftFields.normalizeWeekDays(weekDays));
    shift.setStartTime(CareShiftFields.requireTime(record.get("start_time"), "start_time"));
    shift.setEndTime(CareShiftFields.requireTime(record.get("end_time"), "end_time"));
    shift.setNotes(CareShiftFields.optionalString(record.get("notes")));
    shift.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(shift);
    }
  }

  private void upsertTimeEntry(UUID id, Map<String, Object> record) {
    TimeEntry existing = entityManager.find(TimeEntry.class, id);
    TimeEntry entry = existing != null ? existing : new TimeEntry();
    if (existing == null) {
      entry.setId(id);
      entry.setElderly(
          entityManager.getReference(
              Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
      entry.setCaregiver(
          entityManager.getReference(
              User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
      entry.setClockInAt(TimeEntryFields.toUtcLocalDateTime(record.get("clock_in_at")));
    }

    TimeEntryStatus status = TimeEntryFields.parseStatus(record.get("status"));
    entry.setStatus(status);
    entry.setClockOutAt(TimeEntryFields.toUtcLocalDateTime(record.get("clock_out_at")));
    entry.setCorrectionReason(TimeEntryFields.normalizeReason(record.get("correction_reason")));
    entry.setCorrectedAt(TimeEntryFields.toUtcLocalDateTime(record.get("corrected_at")));
    entry.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(entry);
    }
  }

  private void upsertVisit(UUID id, Map<String, Object> record) {
    VisitFields.validate(record);

    Visit existing = entityManager.find(Visit.class, id);
    Visit visit = existing != null ? existing : new Visit();
    if (existing == null) {
      visit.setId(id);
    }

    VisitModality modality = VisitFields.parseModality(record.get("modality"));
    visit.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    visit.setTitle(VisitFields.optionalTrimmed(record.get("title")));
    visit.setProfessional(VisitFields.optionalTrimmed(record.get("professional")));
    visit.setModality(modality);
    visit.setVisitDate(CareShiftFields.requireDate(record.get("visit_date"), "visit_date"));
    visit.setStartTime(CareShiftFields.requireTime(record.get("start_time"), "start_time"));
    visit.setEndTime(CareShiftFields.requireTime(record.get("end_time"), "end_time"));
    visit.setLocation(VisitFields.resolveLocation(modality, record.get("location")));
    visit.setAttendee(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("attendee_id"))));
    visit.setNotes(VisitFields.optionalTrimmed(record.get("notes")));
    visit.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(visit);
    }
  }

  private void upsertPantryItem(UUID id, Map<String, Object> record, UUID actorId) {
    PantryItem existing = entityManager.find(PantryItem.class, id);
    boolean legacyNullQuantity =
        existing != null && existing.getQuantity() == null && record.get("quantity") == null;
    PantryItemFields.validate(record, legacyNullQuantity);

    PantryItem item = existing != null ? existing : new PantryItem();
    if (existing == null) {
      item.setId(id);
      // El autor lo fija el servidor: el cliente no puede falsear added_by.
      item.setAddedBy(entityManager.getReference(User.class, actorId));
    }

    PantryItemStatus status = PantryItemFields.parseStatus(record.get("status"));
    item.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    item.setName(PantryItemFields.normalizeName(Objects.toString(record.get("name"), null)));
    item.setNote(PantryItemFields.normalizeNote(Objects.toString(record.get("note"), null)));
    item.setQuantity(
        legacyNullQuantity ? null : PantryItemFields.normalizeQuantity(record.get("quantity")));
    item.setUnit(PantryItemFields.normalizeUnit(Objects.toString(record.get("unit"), null)));
    item.setBrand(PantryItemFields.normalizeBrand(Objects.toString(record.get("brand"), null)));
    if (status == PantryItemStatus.BOUGHT) {
      // Solo se sellan al pasar a BOUGHT; reenviar un producto ya tachado no cambia quién ni
      // cuándo.
      if (item.getStatus() != PantryItemStatus.BOUGHT || item.getBoughtAt() == null) {
        item.setBoughtBy(entityManager.getReference(User.class, actorId));
        item.setBoughtAt(currentDbUtcDateTime());
      }
    } else {
      item.setBoughtBy(null);
      item.setBoughtAt(null);
    }
    item.setStatus(status);
    item.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(item);
    }
  }

  private LocalDateTime currentDbUtcDateTime() {
    LocalDateTime now =
        jdbc.getJdbcTemplate()
            .queryForObject("SELECT clock_timestamp() AT TIME ZONE 'UTC'", LocalDateTime.class);
    return now != null ? now : LocalDateTime.now(ZoneOffset.UTC);
  }

  private void upsertMedication(UUID id, Map<String, Object> record) {
    Medication existing = entityManager.find(Medication.class, id);

    Medication medication = existing != null ? existing : new Medication();
    if (existing == null) {
      medication.setId(id);
    }

    medication.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    medication.setName(asString(record.get("name")));
    medication.setActiveIngredient(asString(record.get("active_ingredient")));
    medication.setFormat(MedicationFormat.valueOf(record.get("format").toString()));
    medication.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(medication);
    }
  }

  private void upsertPrescription(UUID id, Map<String, Object> record) {
    Prescription existing = entityManager.find(Prescription.class, id);

    Prescription prescription = existing != null ? existing : new Prescription();
    if (existing == null) {
      prescription.setId(id);
    }

    prescription.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    prescription.setMedication(
        entityManager.getReference(
            Medication.class, SyncTimestamps.parseUuid(record.get("medication_id"))));
    prescription.setDoseAmount(new BigDecimal(record.get("dose_amount").toString()));
    prescription.setDoseUnit(asString(record.get("dose_unit")));
    prescription.setFrequencyHours(((Number) record.get("frequency_hours")).intValue());
    prescription.setIntakeTime(SyncTimestamps.parseTime(record.get("intake_time")));
    prescription.setStartDate(SyncTimestamps.parseDate(record.get("start_date")));
    prescription.setEndDate(SyncTimestamps.parseDate(record.get("end_date")));
    prescription.setInstructions(asString(record.get("instructions")));
    prescription.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(prescription);
    }
  }

  private void upsertRoutine(UUID id, Map<String, Object> record) {
    Routine existing = entityManager.find(Routine.class, id);

    Routine routine = existing != null ? existing : new Routine();
    if (existing == null) {
      routine.setId(id);
    }

    routine.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    routine.setTitle(asString(record.get("title")));
    routine.setDescription(asString(record.get("description")));
    routine.setRecurrence(RoutineRecurrence.valueOf(record.get("recurrence").toString()));
    routine.setScheduledTime(SyncTimestamps.parseTime(record.get("scheduled_time")));
    if (record.containsKey("is_critical")) {
      routine.setIsCritical(asBoolean(record.get("is_critical")));
    } else if (existing == null) {
      routine.setIsCritical(false);
    }
    if (record.containsKey("specific_dates"))
      routine.setSpecificDates(asString(record.get("specific_dates")));
    if (record.containsKey("week_days")) routine.setWeekDays(asString(record.get("week_days")));
    if (record.containsKey("month_day")) {
      Object value = record.get("month_day");
      if (value != null
          && (!(value instanceof Number number)
              || number.intValue() < 1
              || number.intValue() > 31
              || number.doubleValue() != number.intValue())) {
        throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.BAD_REQUEST, "month_day debe estar entre 1 y 31.");
      }
      routine.setMonthDay(value == null ? null : ((Number) value).intValue());
    }
    if (record.containsKey("is_end_of_month"))
      routine.setIsEndOfMonth(nullableBoolean(record.get("is_end_of_month")));
    if (record.containsKey("start_date"))
      routine.setStartDate(SyncTimestamps.parseDate(record.get("start_date")));
    if (record.containsKey("end_date"))
      routine.setEndDate(SyncTimestamps.parseDate(record.get("end_date")));
    routine.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(routine);
    }
  }

  private void upsertDailyTask(UUID id, Map<String, Object> record) {
    DailyTask existing = entityManager.find(DailyTask.class, id);

    DailyTask task = existing != null ? existing : new DailyTask();
    if (existing == null) {
      task.setId(id);
    }

    task.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    UUID routineId = SyncTimestamps.parseUuid(record.get("routine_id"));
    task.setRoutine(
        routineId != null ? entityManager.getReference(Routine.class, routineId) : null);
    UUID caregiverId = SyncTimestamps.parseUuid(record.get("caregiver_id"));
    task.setCaregiver(
        caregiverId != null ? entityManager.getReference(User.class, caregiverId) : null);
    task.setTitle(asString(record.get("title")));
    task.setScheduledDate(SyncTimestamps.parseDate(record.get("scheduled_date")));
    if (record.containsKey("title")) task.setTitle(asString(record.get("title")));
    task.setStatus(TaskStatus.valueOf(record.get("status").toString()));
    task.setCompletedAt(SyncTimestamps.parseDateTimeMillis(record.get("completed_at")));
    task.setNotes(asString(record.get("notes")));
    task.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(task);
    }
    entityManager.flush();
    careAlertService.onDailyTaskUpserted(id);
  }

  private void upsertMedicationLog(UUID id, Map<String, Object> record) {
    MedicationLog existing = entityManager.find(MedicationLog.class, id);
    if (existing != null) {
      // First-write wins: never rewrite actor, status, timestamps or re-emit effects.
      return;
    }

    // Defensive unique-slot check inside the same sync transaction/advisory lock.
    LocalDateTime scheduled = SyncTimestamps.parseDateTimeMillis(record.get("scheduled_time"));
    UUID prescriptionId = SyncTimestamps.parseUuid(record.get("prescription_id"));
    if (prescriptionId != null && scheduled != null) {
      var bySlot =
          jdbc.queryForList(
              """
              SELECT id FROM medication_logs
              WHERE prescription_id = :prescriptionId AND scheduled_time = :scheduled
              """,
              Map.of("prescriptionId", prescriptionId, "scheduled", scheduled));
      if (!bySlot.isEmpty()) {
        return;
      }
    }

    MedicationLog log = new MedicationLog();
    log.setId(id);
    log.setPrescription(entityManager.getReference(Prescription.class, prescriptionId));
    log.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    log.setScheduledTime(scheduled);
    log.setAdministeredAt(SyncTimestamps.parseDateTimeMillis(record.get("administered_at")));
    log.setStatus(MedicationLogStatus.valueOf(record.get("status").toString()));
    log.setExceptionReason(asString(record.get("exception_reason")));
    log.setDeletedAt(null);
    entityManager.persist(log);
    entityManager.flush();
    careAlertService.onMedicationLogUpserted(id);
  }

  private void upsertIncident(UUID id, Map<String, Object> record) {
    Incident existing = entityManager.find(Incident.class, id);

    Incident incident = existing != null ? existing : new Incident();
    if (existing == null) {
      incident.setId(id);
    }

    incident.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    incident.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    incident.setSeverity(IncidentSeverity.valueOf(record.get("severity").toString()));
    incident.setType(IncidentType.valueOf(record.get("type").toString()));
    incident.setDescription(asString(record.get("description")));
    incident.setOccurredAt(SyncTimestamps.parseDateTimeMillis(record.get("occurred_at")));
    incident.setRequiresMedicalAttention(asBoolean(record.get("requires_medical_attention")));
    incident.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(incident);
    }
    entityManager.flush();
    careAlertService.onIncidentUpserted(id);
  }

  private void upsertCustomVitalType(UUID id, Map<String, Object> record) {
    CustomVitalFields.validateCustomVitalType(record);
    if (entityManager.find(CustomVitalType.class, id) != null) {
      return;
    }

    String cleanName = CustomVitalFields.cleanText(record.get("name"));
    CustomVitalType customVitalType = new CustomVitalType();
    customVitalType.setId(id);
    customVitalType.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    customVitalType.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    customVitalType.setName(cleanName);
    customVitalType.setNormalizedName(CustomVitalFields.normalizeName(cleanName));
    customVitalType.setUnit(CustomVitalFields.cleanText(record.get("unit")));
    customVitalType.setDeletedAt(null);
    entityManager.persist(customVitalType);
    entityManager.flush();
  }

  private void upsertVitalSign(UUID id, Map<String, Object> record) {
    if (entityManager.find(VitalSign.class, id) != null) {
      // Recorded vital signs are immutable.
      return;
    }

    VitalSign vitalSign = new VitalSign();
    vitalSign.setId(id);
    vitalSign.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    vitalSign.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    VitalSignType type = CustomVitalFields.parseVitalSignType(record.get("type"));
    vitalSign.setType(type);
    if (record.get("value_primary") != null) {
      vitalSign.setValuePrimary(((Number) record.get("value_primary")).floatValue());
    }
    if (record.get("value_secondary") != null && type != VitalSignType.CUSTOM) {
      vitalSign.setValueSecondary(((Number) record.get("value_secondary")).floatValue());
    } else {
      vitalSign.setValueSecondary(null);
    }
    vitalSign.setUnit(CustomVitalFields.cleanText(record.get("unit")));
    vitalSign.setMeasuredAt(SyncTimestamps.parseDateTimeMillis(record.get("measured_at")));

    if (type == VitalSignType.CUSTOM) {
      UUID customTypeId = SyncTimestamps.parseUuid(record.get("custom_vital_type_id"));
      CustomVitalType customType = entityManager.find(CustomVitalType.class, customTypeId);
      vitalSign.setCustomVitalType(
          customType != null
              ? customType
              : entityManager.getReference(CustomVitalType.class, customTypeId));
      String snapshotName = CustomVitalFields.cleanText(record.get("custom_name"));
      if (snapshotName.isEmpty() && customType != null) {
        snapshotName = customType.getName();
      }
      vitalSign.setCustomName(snapshotName.isEmpty() ? null : snapshotName);
    } else {
      vitalSign.setCustomVitalType(null);
      vitalSign.setCustomName(null);
    }

    vitalSign.setDeletedAt(null);
    entityManager.persist(vitalSign);
  }

  private void upsertHandoverAudio(UUID id, Map<String, Object> record) {
    HandoverAudio existing = entityManager.find(HandoverAudio.class, id);

    HandoverAudio audio = existing != null ? existing : new HandoverAudio();
    if (existing == null) {
      audio.setId(id);
    }

    audio.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    audio.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    audio.setRecordedAt(SyncTimestamps.parseDateTimeMillis(record.get("recorded_at")));
    audio.setDeletedAt(null);

    String incomingUrl = asString(record.get("audio_url"));
    AudioUrlType incomingUrlType = parseAudioUrlType(record.get("url_type"), incomingUrl);
    applyHandoverAudioUrl(audio, existing, incomingUrl, incomingUrlType);

    AudioProcessingStatus incomingStatus =
        parseAudioProcessingStatus(record.get("processing_status"));
    boolean protectServerProgress =
        existing != null
            && processingRank(existing.getProcessingStatus()) > processingRank(incomingStatus);

    if (!protectServerProgress) {
      audio.setProcessingStatus(incomingStatus);
      audio.setTranscriptionText(asString(record.get("transcription_text")));
      audio.setExtractedTags(asString(record.get("extracted_tags")));
    }
    // Summary is caregiver-editable even after server processing completes.
    if (record.containsKey("summary_text")) {
      audio.setSummaryText(asString(record.get("summary_text")));
    }
    // When protectServerProgress: keep existing status, transcription, and tags.

    if (existing == null) {
      entityManager.persist(audio);
    }

    if (audio.getProcessingStatus() == AudioProcessingStatus.UPLOADED) {
      enqueueHandoverProcessingAfterCommit(audio.getId());
    }
  }

  private void upsertHandoverExtraction(UUID id, Map<String, Object> record) {
    HandoverExtraction existing = entityManager.find(HandoverExtraction.class, id);

    HandoverExtraction extraction = existing != null ? existing : new HandoverExtraction();
    if (existing == null) {
      extraction.setId(id);
    }

    extraction.setHandoverAudio(
        entityManager.getReference(
            HandoverAudio.class, SyncTimestamps.parseUuid(record.get("handover_audio_id"))));
    extraction.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    extraction.setType(
        com.oreodoble.easycare_backend.model.enums.HandoverExtractionType.valueOf(
            record.get("type").toString().trim().toUpperCase()));
    extraction.setStatus(
        com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus.valueOf(
            record.get("status").toString().trim().toUpperCase()));
    extraction.setPayloadJson(asString(record.get("payload_json")));
    extraction.setMatchedEntityId(SyncTimestamps.parseUuid(record.get("matched_entity_id")));
    extraction.setDuplicateOfId(SyncTimestamps.parseUuid(record.get("duplicate_of_id")));
    extraction.setSourceExcerpt(asString(record.get("source_excerpt")));
    if (record.get("confidence") != null) {
      extraction.setConfidence(((Number) record.get("confidence")).floatValue());
    } else {
      extraction.setConfidence(null);
    }
    extraction.setDeletedAt(null);

    if (existing == null) {
      entityManager.persist(extraction);
    }
  }

  private void upsertPrescriptionScan(UUID id, Map<String, Object> record) {
    PrescriptionScan existing = entityManager.find(PrescriptionScan.class, id);

    PrescriptionScan scan = existing != null ? existing : new PrescriptionScan();
    if (existing == null) {
      scan.setId(id);
    }

    scan.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    scan.setCoordinator(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("coordinator_id"))));
    LocalDateTime scannedAt = SyncTimestamps.parseDateTimeMillis(record.get("scanned_at"));
    scan.setScannedAt(
        scannedAt != null
            ? scannedAt
            : existing != null && existing.getScannedAt() != null
                ? existing.getScannedAt()
                : LocalDateTime.now());
    scan.setDeletedAt(null);

    String incomingUrl = asString(record.get("image_url"));
    PrescriptionScanUrlType incomingUrlType =
        parsePrescriptionScanUrlType(record.get("url_type"), incomingUrl);
    applyPrescriptionScanUrl(scan, existing, incomingUrl, incomingUrlType);

    PrescriptionScanProcessingStatus incomingStatus =
        parsePrescriptionScanProcessingStatus(record.get("processing_status"));
    boolean protectServerProgress =
        existing != null
            && prescriptionScanProcessingRank(existing.getProcessingStatus())
                > prescriptionScanProcessingRank(incomingStatus);

    if (!protectServerProgress) {
      scan.setProcessingStatus(incomingStatus);
      if (record.containsKey("failure_code")) {
        scan.setFailureCode(parsePrescriptionScanFailureCode(record.get("failure_code")));
      }
      if (record.containsKey("failure_message")) {
        String failureMessage = asString(record.get("failure_message"));
        scan.setFailureMessage(
            failureMessage != null && !failureMessage.isBlank() ? failureMessage : null);
      }
    }

    if (existing == null) {
      entityManager.persist(scan);
    }

    if (scan.getProcessingStatus() == PrescriptionScanProcessingStatus.UPLOADED) {
      enqueuePrescriptionScanProcessingAfterCommit(scan.getId());
    }
  }

  private void upsertPrescriptionScanItem(UUID id, Map<String, Object> record) {
    PrescriptionScanItem existing = entityManager.find(PrescriptionScanItem.class, id);

    PrescriptionScanItem item = existing != null ? existing : new PrescriptionScanItem();
    if (existing == null) {
      item.setId(id);
    }

    UUID scanId = SyncTimestamps.parseUuid(record.get("prescription_scan_id"));
    item.setPrescriptionScan(entityManager.getReference(PrescriptionScan.class, scanId));
    item.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    item.setStatus(
        PrescriptionScanItemStatus.valueOf(record.get("status").toString().trim().toUpperCase()));
    item.setPayloadJson(asString(record.get("payload_json")));
    item.setMatchedMedicationId(SyncTimestamps.parseUuid(record.get("matched_medication_id")));
    item.setMatchedPrescriptionId(SyncTimestamps.parseUuid(record.get("matched_prescription_id")));
    item.setDuplicateOfId(SyncTimestamps.parseUuid(record.get("duplicate_of_id")));
    if (record.get("confidence") != null) {
      item.setConfidence(((Number) record.get("confidence")).floatValue());
    } else {
      item.setConfidence(null);
    }
    item.setDeletedAt(null);

    if (existing == null) {
      entityManager.persist(item);
    }

    // RGPD: wipe ephemeral image once the coordinator finished reviewing every item.
    if (scanId != null
        && (item.getStatus() == PrescriptionScanItemStatus.CONFIRMED
            || item.getStatus() == PrescriptionScanItemStatus.DISMISSED)) {
      enqueuePrescriptionScanImageCleanupAfterCommit(scanId);
    }
  }

  private static void applyPrescriptionScanUrl(
      PrescriptionScan scan,
      PrescriptionScan existing,
      String incomingUrl,
      PrescriptionScanUrlType incomingUrlType) {
    boolean serverHasRemote =
        existing != null
            && existing.getUrlType() == PrescriptionScanUrlType.REMOTE
            && existing.getImageUrl() != null
            && !isLocalDeviceAudioUrl(existing.getImageUrl())
            && !"pending://deleted".equals(existing.getImageUrl());

    if (serverHasRemote) {
      scan.setImageUrl(existing.getImageUrl());
      scan.setUrlType(PrescriptionScanUrlType.REMOTE);
      return;
    }

    if (incomingUrlType == PrescriptionScanUrlType.LOCAL || isLocalDeviceAudioUrl(incomingUrl)) {
      scan.setImageUrl(LOCAL_IMAGE_PLACEHOLDER);
      scan.setUrlType(PrescriptionScanUrlType.LOCAL);
      return;
    }

    if (incomingUrl != null && CloudinaryStorageService.isCloudinaryRef(incomingUrl)) {
      scan.setImageUrl(incomingUrl);
      scan.setUrlType(PrescriptionScanUrlType.REMOTE);
      return;
    }

    if (incomingUrl != null && looksLikeSignedOrPublicHttpUrl(incomingUrl)) {
      scan.setImageUrl(LOCAL_IMAGE_PLACEHOLDER);
      scan.setUrlType(PrescriptionScanUrlType.LOCAL);
      return;
    }

    scan.setImageUrl(incomingUrl != null ? incomingUrl : LOCAL_IMAGE_PLACEHOLDER);
    scan.setUrlType(
        incomingUrl != null ? PrescriptionScanUrlType.REMOTE : PrescriptionScanUrlType.LOCAL);
  }

  private static int prescriptionScanProcessingRank(PrescriptionScanProcessingStatus status) {
    if (status == null) {
      return 0;
    }
    return switch (status) {
      case PENDING, ERROR, UPLOADING -> 0;
      case UPLOADED -> 2;
      case PROCESSING -> 3;
      case EXTRACTING -> 4;
      case COMPLETED -> 5;
    };
  }

  private void enqueuePrescriptionScanProcessingAfterCommit(UUID scanId) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      prescriptionScanProcessingService.processAsync(scanId);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            prescriptionScanProcessingService.processAsync(scanId);
          }
        });
  }

  private void enqueuePrescriptionScanImageCleanupAfterCommit(UUID scanId) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      prescriptionScanService.destroyImageIfReviewComplete(scanId);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            prescriptionScanService.destroyImageIfReviewComplete(scanId);
          }
        });
  }

  private static PrescriptionScanUrlType parsePrescriptionScanUrlType(
      Object value, String imageUrl) {
    if (value != null) {
      try {
        return PrescriptionScanUrlType.valueOf(value.toString().trim().toUpperCase());
      } catch (IllegalArgumentException ignored) {
        // fall through
      }
    }
    return isLocalDeviceAudioUrl(imageUrl)
        ? PrescriptionScanUrlType.LOCAL
        : PrescriptionScanUrlType.REMOTE;
  }

  private static PrescriptionScanProcessingStatus parsePrescriptionScanProcessingStatus(
      Object value) {
    if (value == null) {
      return PrescriptionScanProcessingStatus.PENDING;
    }
    try {
      return PrescriptionScanProcessingStatus.valueOf(value.toString().trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      return PrescriptionScanProcessingStatus.PENDING;
    }
  }

  private static PrescriptionScanFailureCode parsePrescriptionScanFailureCode(Object value) {
    if (value == null || value.toString().isBlank()) {
      return null;
    }
    try {
      return PrescriptionScanFailureCode.valueOf(value.toString().trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  /**
   * Never persist device {@code file://} paths. If the server already has a remote URL / Cloudinary
   * ref, keep it even when the client still reports LOCAL / file:// or a temporary signed HTTPS
   * URL.
   */
  private static void applyHandoverAudioUrl(
      HandoverAudio audio,
      HandoverAudio existing,
      String incomingUrl,
      AudioUrlType incomingUrlType) {
    boolean serverHasRemote =
        existing != null
            && existing.getUrlType() == AudioUrlType.REMOTE
            && existing.getAudioUrl() != null
            && !isLocalDeviceAudioUrl(existing.getAudioUrl());

    if (serverHasRemote) {
      audio.setAudioUrl(existing.getAudioUrl());
      audio.setUrlType(AudioUrlType.REMOTE);
      return;
    }

    if (incomingUrlType == AudioUrlType.LOCAL || isLocalDeviceAudioUrl(incomingUrl)) {
      audio.setAudioUrl(LOCAL_AUDIO_PLACEHOLDER);
      audio.setUrlType(AudioUrlType.LOCAL);
      return;
    }

    // Prefer stable Cloudinary refs; do not persist ephemeral signed delivery URLs from clients.
    if (incomingUrl != null && CloudinaryStorageService.isCloudinaryRef(incomingUrl)) {
      audio.setAudioUrl(incomingUrl);
      audio.setUrlType(AudioUrlType.REMOTE);
      return;
    }

    if (incomingUrl != null && looksLikeSignedOrPublicHttpUrl(incomingUrl)) {
      // Client echoed a delivery URL before the server stored the upload ref — keep placeholder
      // until multipart upload completes (upload endpoint sets the Cloudinary ref).
      audio.setAudioUrl(LOCAL_AUDIO_PLACEHOLDER);
      audio.setUrlType(AudioUrlType.LOCAL);
      return;
    }

    audio.setAudioUrl(incomingUrl != null ? incomingUrl : LOCAL_AUDIO_PLACEHOLDER);
    audio.setUrlType(incomingUrl != null ? AudioUrlType.REMOTE : AudioUrlType.LOCAL);
  }

  private static boolean looksLikeSignedOrPublicHttpUrl(String audioUrl) {
    String trimmed = audioUrl.trim().toLowerCase();
    return trimmed.startsWith("https://") || trimmed.startsWith("http://");
  }

  private static boolean isLocalDeviceAudioUrl(String audioUrl) {
    if (audioUrl == null || audioUrl.isBlank()) {
      return false;
    }
    String trimmed = audioUrl.trim();
    return trimmed.startsWith("file://")
        || trimmed.startsWith("content://")
        || trimmed.startsWith("pending://");
  }

  /**
   * Higher rank = further along the server pipeline. ERROR/PENDING/UPLOADING are pre-upload and
   * must not overwrite UPLOADED/PROCESSING/COMPLETED.
   */
  private static int processingRank(AudioProcessingStatus status) {
    if (status == null) {
      return 0;
    }
    return switch (status) {
      case PENDING, ERROR, UPLOADING -> 0;
      case UPLOADED -> 2;
      case PROCESSING -> 3;
      case EXTRACTING -> 4;
      case COMPLETED -> 5;
    };
  }

  private void enqueueHandoverProcessingAfterCommit(UUID handoverAudioId) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      handoverAudioProcessingService.processAsync(handoverAudioId);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            handoverAudioProcessingService.processAsync(handoverAudioId);
          }
        });
  }

  private static AudioUrlType parseAudioUrlType(Object value, String audioUrl) {
    if (value != null) {
      try {
        return AudioUrlType.valueOf(value.toString().trim().toUpperCase());
      } catch (IllegalArgumentException ignored) {
        // fall through to URL heuristic
      }
    }
    if (audioUrl != null
        && (audioUrl.startsWith("file://")
            || audioUrl.startsWith("content://")
            || audioUrl.startsWith("pending://"))) {
      return AudioUrlType.LOCAL;
    }
    return AudioUrlType.REMOTE;
  }

  private static AudioProcessingStatus parseAudioProcessingStatus(Object value) {
    if (value == null) {
      return AudioProcessingStatus.PENDING;
    }
    try {
      return AudioProcessingStatus.valueOf(value.toString().trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      return AudioProcessingStatus.PENDING;
    }
  }

  private void upsertLogbookAttachment(UUID id, Map<String, Object> record) {
    LogbookAttachment existing = entityManager.find(LogbookAttachment.class, id);
    LogbookAttachment attachment = existing != null ? existing : new LogbookAttachment();
    if (existing == null) {
      attachment.setId(id);
    }

    attachment.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    attachment.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    attachment.setEntryType(
        AttachmentEntryType.valueOf(asString(record.get("entry_type")).trim().toUpperCase()));
    attachment.setEntryId(SyncTimestamps.parseUuid(record.get("entry_id")));
    attachment.setFileName(asString(record.get("file_name")).trim());
    String normalizedMime =
        LogbookAttachmentService.normalizeMimeType(asString(record.get("mime_type")));
    attachment.setMimeType(
        normalizedMime != null ? normalizedMime : asString(record.get("mime_type")));
    attachment.setFileSize(((Number) record.get("file_size")).longValue());

    String incomingUrl = asString(record.get("file_url"));
    AttachmentUrlType incomingUrlType = parseAttachmentUrlType(record.get("url_type"), incomingUrl);
    AttachmentUploadStatus incomingStatus =
        parseAttachmentUploadStatus(record.get("upload_status"));
    applyLogbookAttachmentUrlAndStatus(
        attachment, existing, incomingUrl, incomingUrlType, incomingStatus);

    attachment.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(attachment);
    }
  }

  private static void applyLogbookAttachmentUrlAndStatus(
      LogbookAttachment attachment,
      LogbookAttachment existing,
      String incomingUrl,
      AttachmentUrlType incomingUrlType,
      AttachmentUploadStatus incomingStatus) {
    boolean serverHasRemote =
        existing != null
            && existing.getUrlType() == AttachmentUrlType.REMOTE
            && existing.getFileUrl() != null
            && !isLocalDeviceAudioUrl(existing.getFileUrl());

    if (serverHasRemote) {
      attachment.setFileUrl(existing.getFileUrl());
      attachment.setUrlType(AttachmentUrlType.REMOTE);
      attachment.setUploadStatus(AttachmentUploadStatus.UPLOADED);
      return;
    }

    if (incomingUrlType == AttachmentUrlType.LOCAL
        || isLocalDeviceAudioUrl(incomingUrl)
        || (incomingUrl != null && looksLikeSignedOrPublicHttpUrl(incomingUrl))) {
      attachment.setFileUrl(LOCAL_IMAGE_PLACEHOLDER);
      attachment.setUrlType(AttachmentUrlType.LOCAL);
      attachment.setUploadStatus(
          incomingStatus == AttachmentUploadStatus.ERROR
              ? AttachmentUploadStatus.ERROR
              : AttachmentUploadStatus.PENDING);
      return;
    }

    if (incomingUrl != null && CloudinaryStorageService.isCloudinaryRef(incomingUrl)) {
      attachment.setFileUrl(incomingUrl);
      attachment.setUrlType(AttachmentUrlType.REMOTE);
      attachment.setUploadStatus(AttachmentUploadStatus.UPLOADED);
      return;
    }

    attachment.setFileUrl(LOCAL_IMAGE_PLACEHOLDER);
    attachment.setUrlType(AttachmentUrlType.LOCAL);
    attachment.setUploadStatus(AttachmentUploadStatus.PENDING);
  }

  private static AttachmentUrlType parseAttachmentUrlType(Object value, String fileUrl) {
    if (value != null) {
      try {
        return AttachmentUrlType.valueOf(value.toString().trim().toUpperCase());
      } catch (IllegalArgumentException ignored) {
        // fall through
      }
    }
    return isLocalDeviceAudioUrl(fileUrl) ? AttachmentUrlType.LOCAL : AttachmentUrlType.REMOTE;
  }

  private static AttachmentUploadStatus parseAttachmentUploadStatus(Object value) {
    if (value == null) {
      return AttachmentUploadStatus.PENDING;
    }
    try {
      return AttachmentUploadStatus.valueOf(value.toString().trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      return AttachmentUploadStatus.PENDING;
    }
  }

  private void upsertLogEntry(UUID id, Map<String, Object> record) {
    LogEntry existing = entityManager.find(LogEntry.class, id);

    LogEntry entry = existing != null ? existing : new LogEntry();
    if (existing == null) {
      entry.setId(id);
    }

    entry.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    entry.setCaregiver(
        entityManager.getReference(
            User.class, SyncTimestamps.parseUuid(record.get("caregiver_id"))));
    entry.setCategory(asString(record.get("category")));
    entry.setNotes(asString(record.get("notes")));
    entry.setRawAudioTranscript(asString(record.get("raw_audio_transcript")));
    entry.setRecordedAt(SyncTimestamps.parseDateTimeMillis(record.get("recorded_at")));
    entry.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(entry);
    }
  }

  private void upsertFamilyMessage(UUID id, Map<String, Object> record) {
    FamilyMessage existing = entityManager.find(FamilyMessage.class, id);
    boolean newlyCreated = existing == null;

    FamilyMessage message = newlyCreated ? new FamilyMessage() : existing;
    if (newlyCreated) {
      message.setId(id);
    }

    message.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    message.setSender(
        entityManager.getReference(User.class, SyncTimestamps.parseUuid(record.get("sender_id"))));
    String body = asString(record.get("body"));
    message.setBody(body == null ? "" : body);
    String contentType = asString(record.get("content_type"));
    message.setContentType(contentType == null || contentType.isBlank() ? "text" : contentType);
    applyFamilyMessageMediaUrl(
        message,
        existing,
        asString(record.get("media_url")),
        asString(record.get("media_url_type")));
    message.setDeletedAt(null);
    if (newlyCreated) {
      entityManager.persist(message);
    }
    entityManager.flush();
    familyChatService.onMessageUpserted(id, newlyCreated);
  }

  /**
   * Never persist device {@code file://} paths for chat images. If the server already has a remote
   * Cloudinary ref, keep it even when the client still reports LOCAL / file:// or a temporary
   * signed HTTPS URL.
   */
  private static void applyFamilyMessageMediaUrl(
      FamilyMessage message, FamilyMessage existing, String incomingUrl, String incomingUrlType) {
    boolean serverHasRemote =
        existing != null
            && FamilyMessageMediaService.MEDIA_URL_TYPE_REMOTE.equalsIgnoreCase(
                existing.getMediaUrlType())
            && existing.getMediaUrl() != null
            && !isLocalDeviceAudioUrl(existing.getMediaUrl());

    if (serverHasRemote) {
      message.setMediaUrl(existing.getMediaUrl());
      message.setMediaUrlType(FamilyMessageMediaService.MEDIA_URL_TYPE_REMOTE);
      return;
    }

    boolean incomingLocal =
        FamilyMessageMediaService.MEDIA_URL_TYPE_LOCAL.equalsIgnoreCase(incomingUrlType)
            || isLocalDeviceAudioUrl(incomingUrl);
    if (incomingLocal) {
      message.setMediaUrl(LOCAL_AUDIO_PLACEHOLDER);
      message.setMediaUrlType(FamilyMessageMediaService.MEDIA_URL_TYPE_LOCAL);
      return;
    }

    if (incomingUrl != null && CloudinaryStorageService.isCloudinaryRef(incomingUrl)) {
      message.setMediaUrl(incomingUrl);
      message.setMediaUrlType(FamilyMessageMediaService.MEDIA_URL_TYPE_REMOTE);
      return;
    }

    if (incomingUrl != null && looksLikeSignedOrPublicHttpUrl(incomingUrl)) {
      message.setMediaUrl(LOCAL_AUDIO_PLACEHOLDER);
      message.setMediaUrlType(FamilyMessageMediaService.MEDIA_URL_TYPE_LOCAL);
      return;
    }

    if (incomingUrl == null || incomingUrl.isBlank()) {
      message.setMediaUrl(null);
      message.setMediaUrlType(null);
      return;
    }

    message.setMediaUrl(incomingUrl);
    message.setMediaUrlType(
        incomingUrlType != null && !incomingUrlType.isBlank()
            ? incomingUrlType.trim().toUpperCase()
            : FamilyMessageMediaService.MEDIA_URL_TYPE_REMOTE);
  }

  private void upsertFamilyMessageRead(UUID id, Map<String, Object> record) {
    FamilyMessageRead existing = entityManager.find(FamilyMessageRead.class, id);

    FamilyMessageRead read = existing != null ? existing : new FamilyMessageRead();
    if (existing == null) {
      read.setId(id);
    }

    read.setMessage(
        entityManager.getReference(
            FamilyMessage.class, SyncTimestamps.parseUuid(record.get("message_id"))));
    read.setUser(
        entityManager.getReference(User.class, SyncTimestamps.parseUuid(record.get("user_id"))));
    read.setElderly(
        entityManager.getReference(
            Elderly.class, SyncTimestamps.parseUuid(record.get("elderly_id"))));
    read.setReadAt(SyncTimestamps.parseDateTimeMillis(record.get("read_at")));
    read.setDeletedAt(null);
    if (existing == null) {
      entityManager.persist(read);
    }
  }

  private static java.time.LocalTime toLocalTime(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof java.time.LocalTime localTime) {
      return localTime;
    }
    if (value instanceof java.sql.Time time) {
      return time.toLocalTime();
    }
    return java.time.LocalTime.parse(value.toString());
  }

  private static String asString(Object value) {
    return value == null ? null : value.toString();
  }

  private static Boolean asBoolean(Object value) {
    if (value == null) {
      return false;
    }
    if (value instanceof Boolean bool) {
      return bool;
    }
    return Boolean.parseBoolean(value.toString());
  }

  private static Boolean nullableBoolean(Object value) {
    if (value == null) return null;
    if (value instanceof Boolean bool) return bool;
    if (value instanceof Number number && (number.doubleValue() == 0 || number.doubleValue() == 1))
      return number.intValue() == 1;
    throw new org.springframework.web.server.ResponseStatusException(
        org.springframework.http.HttpStatus.BAD_REQUEST, "Booleano no válido.");
  }

  private record SyncScope(
      Set<UUID> elderlyIds,
      Set<UUID> coordinatorElderlyIds,
      Set<UUID> demotedCoordinatorElderlyIds,
      Set<UUID> userIds,
      Set<UUID> revokedElderlyIds,
      Set<UUID> fullSyncElderlyIds,
      Set<UUID> fullSyncUserIds,
      boolean elderlyProfile,
      UUID selfUserId) {}
}
