package com.oreodoble.kedeia_backend.config;

import com.oreodoble.kedeia_backend.model.CaregiverAssignment;
import com.oreodoble.kedeia_backend.model.DailyTask;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.Medication;
import com.oreodoble.kedeia_backend.model.MedicationLog;
import com.oreodoble.kedeia_backend.model.Prescription;
import com.oreodoble.kedeia_backend.model.Routine;
import com.oreodoble.kedeia_backend.model.User;
import com.oreodoble.kedeia_backend.model.enums.AssignmentStatus;
import com.oreodoble.kedeia_backend.model.enums.MedicationFormat;
import com.oreodoble.kedeia_backend.model.enums.MedicationLogStatus;
import com.oreodoble.kedeia_backend.model.enums.Role;
import com.oreodoble.kedeia_backend.model.enums.RoutineRecurrence;
import com.oreodoble.kedeia_backend.model.enums.TaskStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class DatabaseSeeder implements CommandLineRunner {

  private final EntityManager entityManager;
  private final PasswordEncoder passwordEncoder;

  @Override
  @Transactional
  public void run(String... args) {
    Long count =
        entityManager.createQuery("SELECT COUNT(u) FROM User u", Long.class).getSingleResult();
    if (count > 0) {
      System.out.println("La base de datos ya tiene datos. Omitiendo seeder.");
      return;
    }

    System.out.println("Iniciando inyección de datos de prueba (Seed)...");

    User coordinator =
        User.builder()
            .firstName("Ana")
            .lastName("García")
            .email("ana.coord@kedeia.com")
            .passwordHash(passwordEncoder.encode("password123"))
            .role(Role.FAMILY_COORDINATOR)
            .build();

    User caregiver =
        User.builder()
            .firstName("Carlos")
            .lastName("Martínez")
            .email("carlos.care@kedeia.com")
            .passwordHash(passwordEncoder.encode("password123"))
            .role(Role.CAREGIVER)
            .build();

    entityManager.persist(coordinator);
    entityManager.persist(caregiver);

    Elderly elderly =
        Elderly.builder()
            .familyCoordinator(coordinator)
            .firstName("Don Manuel")
            .lastName("García")
            .birthDate(LocalDate.of(1945, 5, 20))
            .bloodType("O+")
            .allergies("Penicilina")
            .build();

    entityManager.persist(elderly);

    CaregiverAssignment assignment =
        CaregiverAssignment.builder()
            .elderly(elderly)
            .caregiver(caregiver)
            .status(AssignmentStatus.ACTIVE)
            .build();

    entityManager.persist(assignment);

    Medication medication =
        Medication.builder()
            .elderly(elderly)
            .name("Paracetamol")
            .activeIngredient("Paracetamol 500mg")
            .format(MedicationFormat.PILL)
            .build();

    entityManager.persist(medication);

    Prescription prescription =
        Prescription.builder()
            .elderly(elderly)
            .medication(medication)
            .doseAmount(new BigDecimal("1"))
            .doseUnit("pastilla")
            .frequencyHours(8)
            .intakeTime(LocalTime.of(8, 0))
            .startDate(LocalDate.now())
            .instructions("Tomar con las comidas")
            .build();

    entityManager.persist(prescription);

    LocalDate today = LocalDate.now();
    entityManager.persist(
        MedicationLog.builder()
            .prescription(prescription)
            .caregiver(caregiver)
            .scheduledTime(LocalDateTime.of(today.minusDays(1), LocalTime.of(8, 0)))
            .administeredAt(LocalDateTime.of(today.minusDays(1), LocalTime.of(8, 12)))
            .status(MedicationLogStatus.ADMINISTERED)
            .build());
    entityManager.persist(
        MedicationLog.builder()
            .prescription(prescription)
            .caregiver(caregiver)
            .scheduledTime(LocalDateTime.of(today.minusDays(1), LocalTime.of(16, 0)))
            .administeredAt(LocalDateTime.of(today.minusDays(1), LocalTime.of(16, 5)))
            .status(MedicationLogStatus.NOT_ADMINISTERED)
            .exceptionReason("El adulto mayor rechazó la toma")
            .build());

    Routine routine =
        Routine.builder()
            .elderly(elderly)
            .title("Paseo Matutino")
            .description("Paseo de 30 minutos por el parque")
            .recurrence(RoutineRecurrence.DAILY)
            .build();

    entityManager.persist(routine);

    DailyTask task =
        DailyTask.builder()
            .elderly(elderly)
            .routine(routine)
            .caregiver(caregiver)
            .scheduledDate(LocalDate.now())
            .status(TaskStatus.PENDING)
            .build();

    entityManager.persist(task);

    System.out.println("Datos de prueba insertados con éxito.");
  }
}
