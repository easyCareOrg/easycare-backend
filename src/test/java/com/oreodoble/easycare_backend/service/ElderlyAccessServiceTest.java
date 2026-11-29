package com.oreodoble.easycare_backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.CareMembershipRepository;
import com.oreodoble.easycare_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import java.util.Optional;
import java.util.Set;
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
  @Mock private CareMembershipRepository membershipRepository;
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

  @Test
  void permiteCoordinarConMembresiaActivaIndependientementeDelCoordinadorLegado() {
    Elderly elderly = elderlyOf(UUID.randomUUID());
    UUID coCoordinatorId = UUID.randomUUID();
    CareMembership membership =
        membershipOf(
            elderly,
            coCoordinatorId,
            MembershipStatus.ACTIVE,
            Set.of(Role.CAREGIVER, Role.FAMILY_COORDINATOR));
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));
    when(membershipRepository.findByElderlyIdAndUserIdAndStatus(
            elderly.getId(), coCoordinatorId, MembershipStatus.ACTIVE))
        .thenReturn(Optional.of(membership));

    assertThat(service.findOwnedBy(elderly.getId(), coCoordinatorId)).isSameAs(elderly);
  }

  @Test
  void respondeForbiddenSiEsMiembroCuidadorEIntentaOperacionDeCoordinador() {
    Elderly elderly = elderlyOf(UUID.randomUUID());
    UUID caregiverId = UUID.randomUUID();
    CareMembership membership =
        membershipOf(elderly, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));
    when(membershipRepository.findByElderlyIdAndUserIdAndStatus(
            elderly.getId(), caregiverId, MembershipStatus.ACTIVE))
        .thenReturn(Optional.of(membership));

    assertThatThrownBy(() -> service.findOwnedBy(elderly.getId(), caregiverId))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void deniegaAccesoSiLaMembresiaEstaRevocadaAunExistiendoAsignacionLegada() {
    Elderly elderly = elderlyOf(UUID.randomUUID());
    UUID revokedCaregiverId = UUID.randomUUID();
    CareMembership revokedMembership =
        membershipOf(elderly, revokedCaregiverId, MembershipStatus.REVOKED, Set.of(Role.CAREGIVER));
    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));
    when(membershipRepository.findByElderlyIdAndUserIdAndStatus(
            elderly.getId(), revokedCaregiverId, MembershipStatus.ACTIVE))
        .thenReturn(Optional.empty());
    when(membershipRepository.findByElderlyIdAndUserId(elderly.getId(), revokedCaregiverId))
        .thenReturn(Optional.of(revokedMembership));

    assertThatThrownBy(() -> service.findAccessibleBy(elderly.getId(), revokedCaregiverId))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void permiteSubidaDeAdjuntosACuidadorActivoYDeniegaACoordinadorSinRolCuidador() {
    Elderly elderly = elderlyOf(UUID.randomUUID());
    UUID caregiverId = UUID.randomUUID();
    UUID coordinatorOnlyId = UUID.randomUUID();
    CareMembership caregiverMembership =
        membershipOf(elderly, caregiverId, MembershipStatus.ACTIVE, Set.of(Role.CAREGIVER));
    CareMembership coordinatorMembership =
        membershipOf(
            elderly, coordinatorOnlyId, MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));

    when(elderlyRepository.findById(elderly.getId())).thenReturn(Optional.of(elderly));
    when(membershipRepository.findByElderlyIdAndUserIdAndStatus(
            elderly.getId(), caregiverId, MembershipStatus.ACTIVE))
        .thenReturn(Optional.of(caregiverMembership));
    when(membershipRepository.findByElderlyIdAndUserIdAndStatus(
            elderly.getId(), coordinatorOnlyId, MembershipStatus.ACTIVE))
        .thenReturn(Optional.of(coordinatorMembership));

    assertThat(service.findCaregiverAccessibleBy(elderly.getId(), caregiverId)).isSameAs(elderly);
    assertThatThrownBy(() -> service.findCaregiverAccessibleBy(elderly.getId(), coordinatorOnlyId))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  private Elderly elderlyOf(UUID coordinatorId) {
    User coordinator = new User();
    coordinator.setId(coordinatorId);
    Elderly elderly = new Elderly();
    elderly.setId(UUID.randomUUID());
    elderly.setFamilyCoordinator(coordinator);
    return elderly;
  }

  private CareMembership membershipOf(
      Elderly elderly, UUID userId, MembershipStatus status, Set<Role> roles) {
    User user = new User();
    user.setId(userId);
    CareMembership membership =
        CareMembership.builder()
            .elderly(elderly)
            .user(user)
            .status(status)
            .roles(CareMembership.serializeRoles(roles))
            .build();
    membership.setId(UUID.randomUUID());
    return membership;
  }
}
