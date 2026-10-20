package com.oreodoble.kedeia_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oreodoble.kedeia_backend.dto.routine.CreateRoutineRequest;
import com.oreodoble.kedeia_backend.dto.routine.RoutineResponse;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.Routine;
import com.oreodoble.kedeia_backend.model.enums.RoutineRecurrence;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import com.oreodoble.kedeia_backend.repository.RoutineRepository;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RoutineServiceTest {

  @Mock private RoutineRepository routineRepository;

  @Mock private ElderlyRepository elderlyRepository;

  @InjectMocks private RoutineService routineService;

  @Test
  void createsRoutineWithTheElderlyIdFromTheRequestAndCoordinator() {
    UUID coordinatorId = UUID.randomUUID();
    UUID elderlyId = UUID.randomUUID();
    Elderly elderly = new Elderly();
    elderly.setId(elderlyId);
    CreateRoutineRequest request =
        new CreateRoutineRequest(
            elderlyId,
            "  Paseo  ",
            "Caminar después del desayuno",
            RoutineRecurrence.DAILY,
            LocalTime.of(9, 30));
    when(elderlyRepository.findByIdAndFamilyCoordinatorId(elderlyId, coordinatorId))
        .thenReturn(Optional.of(elderly));
    when(routineRepository.save(any(Routine.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoutineResponse response = routineService.create(request, coordinatorId);

    ArgumentCaptor<Routine> routineCaptor = ArgumentCaptor.forClass(Routine.class);
    verify(routineRepository).save(routineCaptor.capture());
    Routine saved = routineCaptor.getValue();
    assertSame(elderly, saved.getElderly());
    assertEquals("Paseo", saved.getTitle());
    assertEquals(RoutineRecurrence.DAILY, saved.getRecurrence());
    assertEquals(LocalTime.of(9, 30), saved.getScheduledTime());
    assertEquals(elderlyId, response.elderlyId());
  }
}
