package com.oreodoble.kedeia_backend.service;

import com.oreodoble.kedeia_backend.dto.daily_task.CreateDailyTaskRequest;
import com.oreodoble.kedeia_backend.dto.daily_task.DailyTaskResponse;
import com.oreodoble.kedeia_backend.dto.daily_task.UpdateDailyTaskRequest;
import com.oreodoble.kedeia_backend.dto.daily_task.UpdateTaskStatusRequest;
import com.oreodoble.kedeia_backend.mapper.DailyTaskMapper;
import com.oreodoble.kedeia_backend.model.DailyTask;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.Routine;
import com.oreodoble.kedeia_backend.model.User;
import com.oreodoble.kedeia_backend.model.enums.AssignmentStatus;
import com.oreodoble.kedeia_backend.model.enums.Role;
import com.oreodoble.kedeia_backend.model.enums.TaskStatus;
import com.oreodoble.kedeia_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.kedeia_backend.repository.DailyTaskRepository;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import com.oreodoble.kedeia_backend.repository.RoutineRepository;
import com.oreodoble.kedeia_backend.repository.UserRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class DailyTaskService {

  private static final Comparator<DailyTask> BY_ROUTINE_TIME =
      Comparator.comparing(
          DailyTaskService::scheduledTimeOf, Comparator.nullsLast(Comparator.naturalOrder()));

  private final DailyTaskRepository dailyTaskRepository;
  private final ElderlyRepository elderlyRepository;
  private final RoutineRepository routineRepository;
  private final UserRepository userRepository;
  private final CaregiverAssignmentRepository caregiverAssignmentRepository;
  private final DailyTaskMapper mapper;

  /** Tareas de una persona mayor; con {@code date} solo las de ese día, ordenadas por hora. */
  @Transactional(readOnly = true)
  public List<DailyTaskResponse> findAll(
      UUID elderlyId, LocalDate date, UUID familyCoordinatorId) {
    ensureCoordinatorOwnsElderly(elderlyId, familyCoordinatorId);
    if (date == null) {
      return dailyTaskRepository.findAllByElderlyIdOrderByScheduledDateAsc(elderlyId).stream()
          .map(mapper::toResponse)
          .toList();
    }
    return dailyTaskRepository.findAllByElderlyIdAndScheduledDate(elderlyId, date).stream()
        .sorted(BY_ROUTINE_TIME)
        .map(mapper::toResponse)
        .toList();
  }

  @Transactional(readOnly = true)
  public DailyTaskResponse findById(UUID id, UUID familyCoordinatorId) {
    return mapper.toResponse(findOwnedTask(id, familyCoordinatorId));
  }

  @Transactional
  public DailyTaskResponse create(CreateDailyTaskRequest request, UUID familyCoordinatorId) {
    Elderly elderly = ensureCoordinatorOwnsElderly(request.elderlyId(), familyCoordinatorId);
    Routine routine = resolveRoutine(request.routineId(), elderly.getId());
    User caregiver = resolveCaregiver(request.caregiverId(), elderly.getId());

    validateUniqueOccurrence(routine, request.scheduledDate(), null);

    DailyTask task =
        DailyTask.builder()
            .elderly(elderly)
            .routine(routine)
            .caregiver(caregiver)
            .scheduledDate(request.scheduledDate())
            .status(TaskStatus.PENDING)
            .notes(request.notes())
            .build();

    return mapper.toResponse(dailyTaskRepository.save(task));
  }

  @Transactional
  public DailyTaskResponse update(
      UUID id, UpdateDailyTaskRequest request, UUID familyCoordinatorId) {
    DailyTask task = findOwnedTask(id, familyCoordinatorId);
    User caregiver = resolveCaregiver(request.caregiverId(), task.getElderly().getId());

    validateUniqueOccurrence(task.getRoutine(), request.scheduledDate(), task.getId());

    task.setCompletedAt(completedAtFor(task, request.status()));
    task.setCaregiver(caregiver);
    task.setScheduledDate(request.scheduledDate());
    task.setStatus(request.status());
    task.setNotes(request.notes());

    return mapper.toResponse(dailyTaskRepository.save(task));
  }

  /** Cambia solo el estado (y opcionalmente las notas), p. ej. al marcar una tarea completada. */
  @Transactional
  public DailyTaskResponse updateStatus(
      UUID id, UpdateTaskStatusRequest request, UUID familyCoordinatorId) {
    DailyTask task = findOwnedTask(id, familyCoordinatorId);

    task.setCompletedAt(completedAtFor(task, request.status()));
    task.setStatus(request.status());
    if (request.notes() != null) {
      task.setNotes(request.notes());
    }

    return mapper.toResponse(dailyTaskRepository.save(task));
  }

  @Transactional
  public void delete(UUID id, UUID familyCoordinatorId) {
    dailyTaskRepository.delete(findOwnedTask(id, familyCoordinatorId));
  }

  private DailyTask findOwnedTask(UUID id, UUID familyCoordinatorId) {
    return dailyTaskRepository
        .findByIdAndElderlyFamilyCoordinatorId(id, familyCoordinatorId)
        .orElseThrow(
            () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tarea diaria no encontrada"));
  }

  private Elderly ensureCoordinatorOwnsElderly(UUID elderlyId, UUID familyCoordinatorId) {
    return elderlyRepository
        .findByIdAndFamilyCoordinatorId(elderlyId, familyCoordinatorId)
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Persona mayor no encontrada para este coordinador"));
  }

  private Routine resolveRoutine(UUID routineId, UUID elderlyId) {
    Routine routine =
        routineRepository
            .findById(routineId)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rutina no encontrada"));
    if (!routine.getElderly().getId().equals(elderlyId)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "La rutina no pertenece a la persona mayor indicada");
    }
    return routine;
  }

  private User resolveCaregiver(UUID caregiverId, UUID elderlyId) {
    if (caregiverId == null) {
      return null;
    }

    User caregiver =
        userRepository
            .findById(caregiverId)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cuidador no encontrado"));
    if (caregiver.getRole() != Role.CAREGIVER) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El usuario seleccionado no es un cuidador");
    }
    if (!caregiverAssignmentRepository.existsByCaregiverIdAndElderlyIdAndStatus(
        caregiverId, elderlyId, AssignmentStatus.ACTIVE)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "El cuidador no tiene una asignación activa para esta persona mayor");
    }
    return caregiver;
  }

  private void validateUniqueOccurrence(Routine routine, LocalDate scheduledDate, UUID taskId) {
    if (routine == null) {
      return;
    }

    boolean alreadyExists =
        taskId == null
            ? dailyTaskRepository.existsByRoutineIdAndScheduledDate(routine.getId(), scheduledDate)
            : dailyTaskRepository.existsByRoutineIdAndScheduledDateAndIdNot(
                routine.getId(), scheduledDate, taskId);
    if (alreadyExists) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Ya existe una tarea para esta rutina en la fecha indicada");
    }
  }

  private LocalDateTime completedAtFor(DailyTask task, TaskStatus newStatus) {
    if (newStatus != TaskStatus.COMPLETED) {
      return null;
    }
    if (task.getStatus() == TaskStatus.COMPLETED && task.getCompletedAt() != null) {
      return task.getCompletedAt();
    }
    return LocalDateTime.now();
  }

  private static LocalTime scheduledTimeOf(DailyTask task) {
    return task.getRoutine() == null ? null : task.getRoutine().getScheduledTime();
  }
}
