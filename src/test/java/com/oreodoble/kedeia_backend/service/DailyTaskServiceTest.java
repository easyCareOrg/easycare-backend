package com.oreodoble.kedeia_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oreodoble.kedeia_backend.dto.daily_task.CreateDailyTaskRequest;
import com.oreodoble.kedeia_backend.dto.daily_task.DailyTaskResponse;
import com.oreodoble.kedeia_backend.dto.daily_task.UpdateDailyTaskRequest;
import com.oreodoble.kedeia_backend.dto.daily_task.UpdateTaskStatusRequest;
import com.oreodoble.kedeia_backend.mapper.DailyTaskMapper;
import com.oreodoble.kedeia_backend.model.DailyTask;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.Routine;
import com.oreodoble.kedeia_backend.model.enums.RoutineRecurrence;
import com.oreodoble.kedeia_backend.model.enums.TaskStatus;
import com.oreodoble.kedeia_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.kedeia_backend.repository.DailyTaskRepository;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import com.oreodoble.kedeia_backend.repository.RoutineRepository;
import com.oreodoble.kedeia_backend.repository.UserRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class DailyTaskServiceTest {

  private static final LocalDate DATE = LocalDate.of(2026, 10, 20);

  @Mock private DailyTaskRepository dailyTaskRepository;
  @Mock private ElderlyRepository elderlyRepository;
  @Mock private RoutineRepository routineRepository;
  @Mock private UserRepository userRepository;
  @Mock private CaregiverAssignmentRepository caregiverAssignmentRepository;
  @Mock private DailyTaskMapper mapper;

  @InjectMocks private DailyTaskService dailyTaskService;

  private UUID coordinatorId;
  private UUID elderlyId;
  private Elderly elderly;

  @BeforeEach
  void setUp() {
    coordinatorId = UUID.randomUUID();
    elderlyId = UUID.randomUUID();
    elderly = new Elderly();
    elderly.setId(elderlyId);
  }

  @Test
  void createGeneratesPendingTaskFromRoutine() {
    UUID routineId = UUID.randomUUID();
    Routine routine = routine(routineId, LocalTime.of(8, 0));
    CreateDailyTaskRequest request =
        new CreateDailyTaskRequest(elderlyId, routineId, null, DATE, "Con apoyo");
    DailyTaskResponse response = response(TaskStatus.PENDING);

    when(elderlyRepository.findByIdAndFamilyCoordinatorId(elderlyId, coordinatorId))
        .thenReturn(Optional.of(elderly));
    when(routineRepository.findById(routineId)).thenReturn(Optional.of(routine));
    when(dailyTaskRepository.existsByRoutineIdAndScheduledDate(routineId, DATE))
        .thenReturn(false);
    when(dailyTaskRepository.save(any(DailyTask.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(mapper.toResponse(any(DailyTask.class))).thenReturn(response);

    DailyTaskResponse result = dailyTaskService.create(request, coordinatorId);

    ArgumentCaptor<DailyTask> captor = ArgumentCaptor.forClass(DailyTask.class);
    verify(dailyTaskRepository).save(captor.capture());
    assertSame(response, result);
    assertSame(routine, captor.getValue().getRoutine());
    assertEquals(TaskStatus.PENDING, captor.getValue().getStatus());
    assertEquals(DATE, captor.getValue().getScheduledDate());
  }

  @Test
  void createRejectsRoutineOfAnotherElderly() {
    UUID routineId = UUID.randomUUID();
    Elderly other = new Elderly();
    other.setId(UUID.randomUUID());
    Routine routine = Routine.builder().elderly(other).build();
    routine.setId(routineId);

    when(elderlyRepository.findByIdAndFamilyCoordinatorId(elderlyId, coordinatorId))
        .thenReturn(Optional.of(elderly));
    when(routineRepository.findById(routineId)).thenReturn(Optional.of(routine));

    ResponseStatusException exception =
        assertThrows(
            ResponseStatusException.class,
            () ->
                dailyTaskService.create(
                    new CreateDailyTaskRequest(elderlyId, routineId, null, DATE, null),
                    coordinatorId));
    assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
  }

  @Test
  void createRejectsDuplicatedRoutineOnSameDate() {
    UUID routineId = UUID.randomUUID();
    when(elderlyRepository.findByIdAndFamilyCoordinatorId(elderlyId, coordinatorId))
        .thenReturn(Optional.of(elderly));
    when(routineRepository.findById(routineId))
        .thenReturn(Optional.of(routine(routineId, LocalTime.of(8, 0))));
    when(dailyTaskRepository.existsByRoutineIdAndScheduledDate(routineId, DATE)).thenReturn(true);

    ResponseStatusException exception =
        assertThrows(
            ResponseStatusException.class,
            () ->
                dailyTaskService.create(
                    new CreateDailyTaskRequest(elderlyId, routineId, null, DATE, null),
                    coordinatorId));
    assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
  }

  @Test
  void updateSetsCompletionTimeWhenTaskIsCompleted() {
    DailyTask task = pendingTask();
    UpdateDailyTaskRequest request =
        new UpdateDailyTaskRequest(null, DATE, TaskStatus.COMPLETED, "Todo bien");

    when(dailyTaskRepository.findByIdAndElderlyFamilyCoordinatorId(task.getId(), coordinatorId))
        .thenReturn(Optional.of(task));
    when(dailyTaskRepository.save(any(DailyTask.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(mapper.toResponse(any(DailyTask.class))).thenReturn(response(TaskStatus.COMPLETED));

    dailyTaskService.update(task.getId(), request, coordinatorId);

    assertEquals(TaskStatus.COMPLETED, task.getStatus());
    assertNotNull(task.getCompletedAt());
    assertEquals("Todo bien", task.getNotes());
  }

  @Test
  void updateStatusKeepsNotesWhenNoneAreSentAndClearsCompletionOnReopen() {
    DailyTask task = pendingTask();
    task.setStatus(TaskStatus.COMPLETED);
    task.setNotes("Sin incidencias");
    task.setCompletedAt(LocalDateTime.now());

    when(dailyTaskRepository.findByIdAndElderlyFamilyCoordinatorId(task.getId(), coordinatorId))
        .thenReturn(Optional.of(task));
    when(dailyTaskRepository.save(any(DailyTask.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(mapper.toResponse(any(DailyTask.class))).thenReturn(response(TaskStatus.PENDING));

    dailyTaskService.updateStatus(
        task.getId(), new UpdateTaskStatusRequest(TaskStatus.PENDING, null), coordinatorId);

    assertEquals(TaskStatus.PENDING, task.getStatus());
    assertNull(task.getCompletedAt());
    assertEquals("Sin incidencias", task.getNotes());
  }

  @Test
  void deleteRemovesOwnedTask() {
    DailyTask task = pendingTask();
    when(dailyTaskRepository.findByIdAndElderlyFamilyCoordinatorId(task.getId(), coordinatorId))
        .thenReturn(Optional.of(task));

    dailyTaskService.delete(task.getId(), coordinatorId);

    verify(dailyTaskRepository).delete(task);
  }

  @Test
  void deleteRejectsTaskNotOwnedByCoordinator() {
    UUID taskId = UUID.randomUUID();
    when(dailyTaskRepository.findByIdAndElderlyFamilyCoordinatorId(taskId, coordinatorId))
        .thenReturn(Optional.empty());

    ResponseStatusException exception =
        assertThrows(
            ResponseStatusException.class, () -> dailyTaskService.delete(taskId, coordinatorId));
    assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
  }

  @Test
  void findAllByDateSortsTasksByRoutineTime() {
    DailyTask late = taskWithRoutineTime(LocalTime.of(21, 0));
    DailyTask early = taskWithRoutineTime(LocalTime.of(8, 0));
    DailyTaskResponse earlyResponse = response(TaskStatus.PENDING);
    DailyTaskResponse lateResponse = response(TaskStatus.COMPLETED);

    when(elderlyRepository.findByIdAndFamilyCoordinatorId(elderlyId, coordinatorId))
        .thenReturn(Optional.of(elderly));
    when(dailyTaskRepository.findAllByElderlyIdAndScheduledDate(elderlyId, DATE))
        .thenReturn(List.of(late, early));
    when(mapper.toResponse(early)).thenReturn(earlyResponse);
    when(mapper.toResponse(late)).thenReturn(lateResponse);

    List<DailyTaskResponse> result = dailyTaskService.findAll(elderlyId, DATE, coordinatorId);

    assertEquals(List.of(earlyResponse, lateResponse), result);
  }

  private Routine routine(UUID id, LocalTime time) {
    Routine routine =
        Routine.builder()
            .elderly(elderly)
            .recurrence(RoutineRecurrence.DAILY)
            .scheduledTime(time)
            .build();
    routine.setId(id);
    return routine;
  }

  private DailyTask pendingTask() {
    DailyTask task =
        DailyTask.builder().elderly(elderly).scheduledDate(DATE).status(TaskStatus.PENDING).build();
    task.setId(UUID.randomUUID());
    return task;
  }

  private DailyTask taskWithRoutineTime(LocalTime time) {
    DailyTask task = pendingTask();
    task.setRoutine(routine(UUID.randomUUID(), time));
    return task;
  }

  private DailyTaskResponse response(TaskStatus status) {
    return new DailyTaskResponse(
        UUID.randomUUID(),
        elderlyId,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        DATE,
        status,
        null,
        null);
  }
}
