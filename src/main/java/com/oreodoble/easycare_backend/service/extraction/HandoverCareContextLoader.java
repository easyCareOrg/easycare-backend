package com.oreodoble.easycare_backend.service.extraction;

import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.VitalSign;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class HandoverCareContextLoader {

  private final EntityManager entityManager;

  public HandoverCareContext load(UUID elderlyId, LocalDateTime recordedAt) {
    LocalDate day = recordedAt.toLocalDate();
    LocalDateTime dayStart = day.atStartOfDay();
    LocalDateTime dayEnd = day.plusDays(1).atStartOfDay();
    LocalDateTime windowStart = recordedAt.minusHours(24);

    List<DailyTask> tasks =
        entityManager
            .createQuery(
                """
                SELECT t FROM DailyTask t
                WHERE t.elderly.id = :elderlyId
                  AND t.scheduledDate = :day
                  AND t.deletedAt IS NULL
                ORDER BY t.title ASC
                """,
                DailyTask.class)
            .setParameter("elderlyId", elderlyId)
            .setParameter("day", day)
            .getResultList();

    List<Prescription> prescriptions =
        entityManager
            .createQuery(
                """
                SELECT p FROM Prescription p
                JOIN FETCH p.medication m
                WHERE p.elderly.id = :elderlyId
                  AND p.deletedAt IS NULL
                  AND p.startDate <= :day
                  AND (p.endDate IS NULL OR p.endDate >= :day)
                ORDER BY p.intakeTime ASC
                """,
                Prescription.class)
            .setParameter("elderlyId", elderlyId)
            .setParameter("day", day)
            .getResultList();

    List<MedicationLog> medicationLogs =
        entityManager
            .createQuery(
                """
                SELECT ml FROM MedicationLog ml
                JOIN FETCH ml.prescription p
                WHERE p.elderly.id = :elderlyId
                  AND ml.scheduledTime >= :from
                  AND ml.scheduledTime < :to
                  AND ml.deletedAt IS NULL
                """,
                MedicationLog.class)
            .setParameter("elderlyId", elderlyId)
            .setParameter("from", dayStart)
            .setParameter("to", dayEnd)
            .getResultList();

    List<Incident> incidents =
        entityManager
            .createQuery(
                """
                SELECT i FROM Incident i
                WHERE i.elderly.id = :elderlyId
                  AND i.occurredAt >= :from
                  AND i.occurredAt < :to
                  AND i.deletedAt IS NULL
                ORDER BY i.occurredAt DESC
                """,
                Incident.class)
            .setParameter("elderlyId", elderlyId)
            .setParameter("from", windowStart)
            .setParameter("to", recordedAt.plusHours(1))
            .getResultList();

    List<VitalSign> vitalSigns =
        entityManager
            .createQuery(
                """
                SELECT v FROM VitalSign v
                WHERE v.elderly.id = :elderlyId
                  AND v.measuredAt >= :from
                  AND v.measuredAt < :to
                  AND v.deletedAt IS NULL
                ORDER BY v.measuredAt DESC
                """,
                VitalSign.class)
            .setParameter("elderlyId", elderlyId)
            .setParameter("from", windowStart)
            .setParameter("to", recordedAt.plusHours(1))
            .getResultList();

    return new HandoverCareContext(
        day, tasks, prescriptions, medicationLogs, incidents, vitalSigns);
  }
}
