package com.oreodoble.kedeia_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.oreodoble.kedeia_backend.dto.elderly.ElderlyIdResponse;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ElderlyServiceTest {

  @Mock private ElderlyRepository elderlyRepository;

  @InjectMocks private ElderlyService elderlyService;

  @Test
  void returnsTheElderlyIdAssociatedWithTheCurrentFamilyCoordinator() {
    UUID coordinatorId = UUID.randomUUID();
    UUID elderlyId = UUID.randomUUID();
    Elderly elderly = new Elderly();
    elderly.setId(elderlyId);
    when(elderlyRepository.findAllByFamilyCoordinatorId(coordinatorId))
        .thenReturn(List.of(elderly));

    ElderlyIdResponse response = elderlyService.findIdForFamilyCoordinator(coordinatorId);

    assertEquals(elderlyId, response.elderlyId());
  }

  @Test
  void rejectsAmbiguousFamilyCoordinatorAssignments() {
    UUID coordinatorId = UUID.randomUUID();
    when(elderlyRepository.findAllByFamilyCoordinatorId(coordinatorId))
        .thenReturn(List.of(new Elderly(), new Elderly()));

    ResponseStatusException exception =
        assertThrows(
            ResponseStatusException.class,
            () -> elderlyService.findIdForFamilyCoordinator(coordinatorId));

    assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
  }
}
