package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.enums.TaskStatus;
import com.oreodoble.easycare_backend.repository.DailyTaskRepository;
import com.oreodoble.easycare_backend.repository.MedicationLogRepository;
import com.oreodoble.easycare_backend.repository.PrescriptionRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class CareAlertOverdueJob {

  private static final int DOSE_GRACE_MINUTES = 30;
  private static final int TASK_GRACE_MINUTES = 20;

  private final PrescriptionRepository prescriptionRepository;
  private final MedicationLogRepository medicationLogRepository;
  private final DailyTaskRepository dailyTaskRepository;
  private final CareAlertService careAlertService;

  @Scheduled(fixedDelayString = "300000", initialDelayString = "60000")
  @Transactional
  public void evaluateOverdue() {
    LocalDateTime nowMadrid = LocalDateTime.now(DoseScheduleCalculator.ZONE);
    LocalDate today = nowMadrid.toLocalDate();
    evaluateOverdueDoses(today, nowMadrid);
    evaluateIncompleteCriticalTasks(today, nowMadrid);
  }

  private void evaluateOverdueDoses(LocalDate today, LocalDateTime nowMadrid) {
    List<Prescription> prescriptions = prescriptionRepository.findActiveWithMedication();
    if (prescriptions.isEmpty()) {
      return;
    }
    List<UUID> prescriptionIds = prescriptions.stream().map(Prescription::getId).toList();
    LocalDateTime rangeFrom = today.minusDays(1).atStartOfDay();
    LocalDateTime rangeTo = today.plusDays(1).atStartOfDay();
    Set<String> existingSlots = new HashSet<>();
    for (Object[] row :
        medicationLogRepository.findSlotsBetween(prescriptionIds, rangeFrom, rangeTo)) {
      UUID prescriptionId = (UUID) row[0];
      LocalDateTime scheduled = (LocalDateTime) row[1];
      if (prescriptionId != null && scheduled != null) {
        existingSlots.add(slotKey(prescriptionId, scheduled));
      }
    }

    for (Prescription prescription : prescriptions) {
      for (int dayOffset = -1; dayOffset <= 0; dayOffset++) {
        LocalDate date = today.plusDays(dayOffset);
        List<LocalDateTime> slots =
            DoseScheduleCalculator.scheduledTimesOn(
                prescription.getIntakeTime(),
                prescription.getFrequencyHours() != null ? prescription.getFrequencyHours() : 0,
                prescription.getStartDate(),
                prescription.getEndDate(),
                date);
        for (LocalDateTime scheduledMadrid : slots) {
          if (nowMadrid.isBefore(scheduledMadrid.plusMinutes(DOSE_GRACE_MINUTES))) {
            continue;
          }
          if (existingSlots.contains(slotKey(prescription.getId(), scheduledMadrid))) {
            continue;
          }
          // Logs may be stored as UTC wall-clock of the same local instant.
          LocalDateTime scheduledUtc =
              scheduledMadrid
                  .atZone(DoseScheduleCalculator.ZONE)
                  .withZoneSameInstant(ZoneOffset.UTC)
                  .toLocalDateTime();
          Optional<MedicationLog> utcLog =
              medicationLogRepository.findByPrescriptionIdAndScheduledTime(
                  prescription.getId(), scheduledUtc);
          Optional<MedicationLog> localLog =
              medicationLogRepository.findByPrescriptionIdAndScheduledTime(
                  prescription.getId(), scheduledMadrid);
          if (utcLog.isPresent() || localLog.isPresent()) {
            continue;
          }
          long epochMs =
              scheduledMadrid.atZone(DoseScheduleCalculator.ZONE).toInstant().toEpochMilli();
          String medName =
              prescription.getMedication() != null
                  ? prescription.getMedication().getName()
                  : "Medicamento";
          careAlertService.createDoseOverdue(
              prescription.getElderly(),
              prescription.getId(),
              medName,
              scheduledUtc,
              epochMs);
        }
      }
    }
  }

  private void evaluateIncompleteCriticalTasks(LocalDate today, LocalDateTime nowMadrid) {
    List<DailyTask> tasks =
        dailyTaskRepository.findCriticalPendingBetween(
            TaskStatus.PENDING, today.minusDays(1), today);
    for (DailyTask task : tasks) {
      if (task.getRoutine() == null || task.getRoutine().getScheduledTime() == null) {
        continue;
      }
      LocalDateTime windowEnd =
          LocalDateTime.of(task.getScheduledDate(), task.getRoutine().getScheduledTime())
              .plusMinutes(TASK_GRACE_MINUTES);
      if (nowMadrid.isBefore(windowEnd)) {
        continue;
      }
      LocalDateTime windowEndUtc =
          windowEnd
              .atZone(DoseScheduleCalculator.ZONE)
              .withZoneSameInstant(ZoneOffset.UTC)
              .toLocalDateTime();
      careAlertService.createTaskIncomplete(task, windowEndUtc);
    }
  }

  private static String slotKey(UUID prescriptionId, LocalDateTime scheduled) {
    return prescriptionId + ":" + scheduled;
  }
}
