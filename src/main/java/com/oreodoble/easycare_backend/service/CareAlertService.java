package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.CareAlert;
import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.Routine;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.CareAlertPriority;
import com.oreodoble.easycare_backend.model.enums.CareAlertType;
import com.oreodoble.easycare_backend.model.enums.IncidentSeverity;
import com.oreodoble.easycare_backend.model.enums.IncidentType;
import com.oreodoble.easycare_backend.model.enums.MedicationLogStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.model.enums.TaskStatus;
import com.oreodoble.easycare_backend.repository.CareAlertRepository;
import com.oreodoble.easycare_backend.repository.CareMembershipRepository;
import com.oreodoble.easycare_backend.repository.DailyTaskRepository;
import com.oreodoble.easycare_backend.repository.IncidentRepository;
import com.oreodoble.easycare_backend.repository.MedicationLogRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class CareAlertService {

  private static final String OMITTED_PREFIX = "Omitido: ";
  private static final String REFUSED_PREFIX = "Rechazado: ";
  private static final String OVERDUE_BODY =
      "Sin confirmación tras 30 min. El dispositivo del cuidador podría estar sin conexión; no implica omisión deliberada.";

  private final CareAlertRepository careAlertRepository;
  private final CareMembershipRepository membershipRepository;
  private final IncidentRepository incidentRepository;
  private final MedicationLogRepository medicationLogRepository;
  private final DailyTaskRepository dailyTaskRepository;
  private final ExpoPushService expoPushService;

  @Transactional
  public void onIncidentUpserted(UUID incidentId) {
    incidentRepository.findDetailedById(incidentId).ifPresent(this::createFromIncident);
  }

  @Transactional
  public void onMedicationLogUpserted(UUID logId) {
    medicationLogRepository.findDetailedById(logId).ifPresent(this::createFromMedicationLog);
  }

  @Transactional
  public void onDailyTaskUpserted(UUID taskId) {
    dailyTaskRepository.findDetailedById(taskId).ifPresent(this::createFromSkippedTask);
  }

  @Transactional
  public void createDoseOverdue(
      Elderly elderly,
      UUID prescriptionId,
      String medicationName,
      LocalDateTime scheduledAt,
      long scheduledEpochMs) {
    if (elderly == null || prescriptionId == null || scheduledAt == null) {
      return;
    }
    createIfAbsent(
        CareAlert.builder()
            .elderly(elderly)
            .type(CareAlertType.DOSE_OVERDUE)
            .priority(CareAlertPriority.WARNING)
            .title("Medicación sin confirmar")
            .body((medicationName != null ? medicationName + ". " : "") + OVERDUE_BODY)
            .reason(null)
            .caregiver(null)
            .caregiverDisplayName(null)
            .eventAt(scheduledAt)
            .receivedAt(utcNow())
            .connectivityUncertain(true)
            .sourceTable("prescriptions")
            .sourceId(prescriptionId)
            .dedupeKey("dose-overdue:" + prescriptionId + ":" + scheduledEpochMs)
            .build());
  }

  @Transactional
  public void createTaskIncomplete(DailyTask task, LocalDateTime windowEnd) {
    if (task == null || task.getId() == null || task.getElderly() == null) {
      return;
    }
    Routine routine = task.getRoutine();
    if (routine == null || !Boolean.TRUE.equals(routine.getIsCritical())) {
      return;
    }
    String title = task.getTitle() != null ? task.getTitle() : routine.getTitle();
    createIfAbsent(
        CareAlert.builder()
            .elderly(task.getElderly())
            .type(CareAlertType.TASK_CRITICAL_INCOMPLETE)
            .priority(CareAlertPriority.CRITICAL)
            .title("Tarea crítica incompleta")
            .body(title != null ? title : "Tarea crítica")
            .reason(null)
            .caregiver(task.getCaregiver())
            .caregiverDisplayName(displayName(task.getCaregiver()))
            .eventAt(windowEnd != null ? windowEnd : utcNow())
            .receivedAt(utcNow())
            .connectivityUncertain(false)
            .sourceTable("daily_tasks")
            .sourceId(task.getId())
            .dedupeKey("task-incomplete:" + task.getId())
            .build());
  }

  public List<UUID> resolveCoordinatorUserIds(UUID elderlyId) {
    Set<UUID> ids = new LinkedHashSet<>();
    if (elderlyId == null) {
      return List.of();
    }
    List<CareMembership> memberships =
        membershipRepository.findByElderlyIdAndStatusWithUser(elderlyId, MembershipStatus.ACTIVE);
    for (CareMembership membership : memberships) {
      if (membership.hasRole(Role.FAMILY_COORDINATOR) && membership.getUser() != null) {
        ids.add(membership.getUser().getId());
      }
    }
    return new ArrayList<>(ids);
  }

  private void createFromIncident(Incident incident) {
    CareAlertPriority priority =
        incident.getSeverity() == IncidentSeverity.HIGH
                || incident.getSeverity() == IncidentSeverity.CRITICAL
            ? CareAlertPriority.CRITICAL
            : CareAlertPriority.WARNING;
    String reason =
        incident.getDescription() == null || incident.getDescription().isBlank()
            ? null
            : incident.getDescription().trim();
    createIfAbsent(
        CareAlert.builder()
            .elderly(incident.getElderly())
            .type(CareAlertType.INCIDENT)
            .priority(priority)
            .title("Nueva incidencia: " + incidentTypeLabel(incident.getType()))
            .body(reason != null ? reason : "No indicado")
            .reason(reason)
            .caregiver(incident.getCaregiver())
            .caregiverDisplayName(displayName(incident.getCaregiver()))
            .eventAt(incident.getOccurredAt() != null ? incident.getOccurredAt() : utcNow())
            .receivedAt(utcNow())
            .connectivityUncertain(false)
            .sourceTable("incidents")
            .sourceId(incident.getId())
            .dedupeKey("incident:" + incident.getId())
            .build());
  }

  private void createFromMedicationLog(MedicationLog log) {
    if (log.getStatus() != MedicationLogStatus.NOT_ADMINISTERED
        || log.getPrescription() == null
        || log.getPrescription().getElderly() == null) {
      return;
    }
    boolean refused =
        log.getExceptionReason() != null && log.getExceptionReason().startsWith(REFUSED_PREFIX);
    CareAlertType type = refused ? CareAlertType.DOSE_REFUSED : CareAlertType.DOSE_OMITTED;
    String reason = stripReasonPrefix(log.getExceptionReason());
    String medName =
        log.getPrescription().getMedication() != null
            ? log.getPrescription().getMedication().getName()
            : "Medicamento";
    long scheduledMs =
        log.getScheduledTime() != null
            ? log.getScheduledTime().toInstant(ZoneOffset.UTC).toEpochMilli()
            : 0L;
    createIfAbsent(
        CareAlert.builder()
            .elderly(log.getPrescription().getElderly())
            .type(type)
            .priority(CareAlertPriority.CRITICAL)
            .title(refused ? "Medicación rechazada" : "Medicación omitida")
            .body(medName + (reason != null ? ": " + reason : ""))
            .reason(reason)
            .caregiver(log.getCaregiver())
            .caregiverDisplayName(displayName(log.getCaregiver()))
            .eventAt(log.getScheduledTime() != null ? log.getScheduledTime() : utcNow())
            .receivedAt(utcNow())
            .connectivityUncertain(false)
            .sourceTable("medication_logs")
            .sourceId(log.getId())
            .dedupeKey(
                "dose-exception:" + log.getPrescription().getId() + ":" + scheduledMs)
            .build());
  }

  private void createFromSkippedTask(DailyTask task) {
    if (task.getStatus() != TaskStatus.SKIPPED || task.getElderly() == null) {
      return;
    }
    Routine routine = task.getRoutine();
    if (routine == null || !Boolean.TRUE.equals(routine.getIsCritical())) {
      return;
    }
    String title = task.getTitle() != null ? task.getTitle() : routine.getTitle();
    createIfAbsent(
        CareAlert.builder()
            .elderly(task.getElderly())
            .type(CareAlertType.TASK_CRITICAL_SKIPPED)
            .priority(CareAlertPriority.CRITICAL)
            .title("Tarea crítica omitida")
            .body(title != null ? title : "Tarea crítica")
            .reason(task.getNotes())
            .caregiver(task.getCaregiver())
            .caregiverDisplayName(displayName(task.getCaregiver()))
            .eventAt(task.getUpdatedAt() != null ? task.getUpdatedAt() : utcNow())
            .receivedAt(utcNow())
            .connectivityUncertain(false)
            .sourceTable("daily_tasks")
            .sourceId(task.getId())
            .dedupeKey("task-skipped:" + task.getId())
            .build());
  }

  private void createIfAbsent(CareAlert draft) {
    if (careAlertRepository.existsByDedupeKey(draft.getDedupeKey())) {
      return;
    }
    if (draft.getId() == null) {
      draft.setId(UUID.randomUUID());
    }
    CareAlert saved = careAlertRepository.save(draft);
    UUID elderlyId = saved.getElderly().getId();
    List<UUID> recipients = resolveCoordinatorUserIds(elderlyId);
    enqueuePushAfterCommit(
        saved.getId(),
        elderlyId,
        saved.getType().name(),
        saved.getPriority().name(),
        saved.getTitle(),
        saved.getBody(),
        recipients);
  }

  private void enqueuePushAfterCommit(
      UUID alertId,
      UUID elderlyId,
      String type,
      String priority,
      String title,
      String body,
      List<UUID> recipients) {
    if (recipients.isEmpty()) {
      return;
    }
    Runnable send =
        () ->
            expoPushService.sendCareAlert(
                alertId, elderlyId, type, priority, title, body, recipients);
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      send.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            send.run();
          }
        });
  }

  private static LocalDateTime utcNow() {
    return LocalDateTime.now(ZoneOffset.UTC);
  }

  private static String displayName(User user) {
    if (user == null) {
      return null;
    }
    String first = user.getFirstName() != null ? user.getFirstName().trim() : "";
    String last = user.getLastName() != null ? user.getLastName().trim() : "";
    String full = (first + " " + last).trim();
    return full.isEmpty() ? null : full;
  }

  private static String stripReasonPrefix(String reason) {
    if (reason == null || reason.isBlank()) {
      return null;
    }
    if (reason.startsWith(OMITTED_PREFIX)) {
      return reason.substring(OMITTED_PREFIX.length()).trim();
    }
    if (reason.startsWith(REFUSED_PREFIX)) {
      return reason.substring(REFUSED_PREFIX.length()).trim();
    }
    return reason.trim();
  }

  private static String incidentTypeLabel(IncidentType type) {
    if (type == null) {
      return "Incidencia";
    }
    return switch (type) {
      case FALL -> "Caída";
      case BEHAVIORAL_CHANGE -> "Alteración conductual";
      case MEDICAL_SITUATION -> "Urgencia médica";
      case OTHER -> "Otra";
    };
  }
}
