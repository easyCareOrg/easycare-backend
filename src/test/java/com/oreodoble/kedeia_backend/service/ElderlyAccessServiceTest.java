package com.oreodoble.kedeia_backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.User;
import com.oreodoble.kedeia_backend.model.enums.AssignmentStatus;
import com.oreodoble.kedeia_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ElderlyAccessServiceTest {

  @Mock private ElderlyRepository elderlyRepository;
  @Mock private CaregiverAssignmentRepository assignmentRepository;
  @InjectMocks private ElderlyAccessService service;

  @Test
  void devuelveElAncianoSiElCoordinadorEsSuFamilia() {
    UUID coordinatorId = UUID.randomUUID();
    Elderly elderly = elderlyOf(coordinatorId);
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));

    assertThat(service.findOwnedBy(elderly.getId(), coordinatorId)).isSameAs(elderly);
  }

  @Test
  void respondeNotFoundSiElAnocianoEsDeOtraFamilia() {
    Elderly elderly = elderlyOf(UUID.randomUUID());
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));

    assertThatThrownBy(() -> service.findOwnedBy(elderly.getId(), UUID.randomUUID()))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void respondeNotFoundSiElAnocianoNoExiste() {
    UUID elderlyId = UUID.randomUUID();
    when(elderlyRepository.findById(elderlyId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.findOwnedBy(elderlyId, UUID.randomUUID()))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void bloqueoDevuelveElAncianoSiElCoordinadorEsSuFamilia() {
    UUID coordinatorId = UUID.randomUUID();
    Elderly elderly = elderlyOf(coordinatorId);
    when(elderlyRepository.findLockedById(elderly.getId())).thenReturn(Optional.of(elderly));

    assertThat(service.lockOwnedBy(elderly.getId(), coordinatorId)).isSameAs(elderly);
  }

  @Test
  void bloqueoRespondeNotFoundSiElAncianoEsDeOtraFamilia() {
    Elderly elderly = elderlyOf(UUID.randomUUID());
    when(elderlyRepository.findLockedById(elderly.getId())).thenReturn(Optional.of(elderly));

    assertThatThrownBy(() -> service.lockOwnedBy(elderly.getId(), UUID.randomUUID()))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void accesoLecturaPermitidoAlCuidadorConAsignacionActiva() {
    UUID caregiverId = UUID.randomUUID();
    Elderly elderly = elderlyOf(UUID.randomUUID());
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));
    when(assignmentRepository.existsByElderlyIdAndCaregiverIdAndStatus(
            elderly.getId(), caregiverId, AssignmentStatus.ACTIVE))
        .thenReturn(true);

    assertThat(service.findAccessibleBy(elderly.getId(), caregiverId)).isSameAs(elderly);
  }

  @Test
  void accesoLecturaPermitidoAlResponsableDeLaFamilia() {
    UUID coordinatorId = UUID.randomUUID();
    Elderly elderly = elderlyOf(coordinatorId);
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));

    assertThat(service.findAccessibleBy(elderly.getId(), coordinatorId)).isSameAs(elderly);
  }

  @Test
  void accesoDenegadoAUsuarioSinRelacionConElAnciano() {
    Elderly elderly = elderlyOf(UUID.randomUUID());
    UUID outsiderId = UUID.randomUUID();
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));
    when(assignmentRepository.existsByElderlyIdAndCaregiverIdAndStatus(
            any(), eq(outsiderId), eq(AssignmentStatus.ACTIVE)))
        .thenReturn(false);

    assertThatThrownBy(() -> service.findAccessibleBy(elderly.getId(), outsiderId))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  private Elderly elderlyOf(UUID coordinatorId) {
    User coordinator = new User();
    coordinator.setId(coordinatorId);
    Elderly elderly = new Elderly();
    elderly.setId(UUID.randomUUID());
    elderly.setFamilyCoordinator(coordinator);
    return elderly;
  }
}
