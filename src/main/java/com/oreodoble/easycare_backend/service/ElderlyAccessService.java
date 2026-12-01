package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.CareMembershipRepository;
import com.oreodoble.easycare_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ElderlyAccessService {

  private final ElderlyRepository elderlyRepository;
  private final CareMembershipRepository membershipRepository;
  private final CaregiverAssignmentRepository assignmentRepository;

  @Autowired
  public ElderlyAccessService(
      ElderlyRepository elderlyRepository,
      CareMembershipRepository membershipRepository,
      CaregiverAssignmentRepository assignmentRepository) {
    this.elderlyRepository = elderlyRepository;
    this.membershipRepository = membershipRepository;
    this.assignmentRepository = assignmentRepository;
  }

  public Elderly findOwnedBy(UUID elderlyId, UUID coordinatorId) {
    return requireCoordinator(elderlyRepository.findById(elderlyId), coordinatorId);
  }

  // Bloquea la fila del adulto mayor hasta el fin de la transacción: dos reintentos simultáneos
  // de la misma alta se ejecutan en serie y el segundo encuentra el registro ya creado
  public Elderly lockOwnedBy(UUID elderlyId, UUID coordinatorId) {
    return requireCoordinator(elderlyRepository.findLockedById(elderlyId), coordinatorId);
  }

  // Miembro del círculo de cuidado con membresía activa (Coordinador o Cuidador)
  public Elderly findAccessibleBy(UUID elderlyId, UUID userId) {
    Elderly elderly = elderlyRepository.findById(elderlyId).orElseThrow(this::notFound);

    if (membershipRepository != null) {
      Optional<CareMembership> membershipOpt =
          membershipRepository.findByElderlyIdAndUserIdAndStatus(
              elderlyId, userId, MembershipStatus.ACTIVE);
      if (membershipOpt.isPresent()) {
        CareMembership membership = membershipOpt.get();
        if (membership.hasRole(Role.FAMILY_COORDINATOR) || membership.hasRole(Role.CAREGIVER)) {
          return elderly;
        }
        throw notFound();
      }
      // Si la membresía existe pero fue revocada o desactivada, denegar acceso
      if (membershipRepository.findByElderlyIdAndUserId(elderlyId, userId).isPresent()) {
        throw notFound();
      }
    }

    // Fallback de transición para mocks o registros legacy sin membresía materializada aún
    boolean isLegacyCoordinator =
        elderly.getFamilyCoordinator() != null
            && elderly.getFamilyCoordinator().getId() != null
            && elderly.getFamilyCoordinator().getId().equals(userId);
    boolean isLegacyActiveCaregiver =
        assignmentRepository != null
            && assignmentRepository.existsByElderlyIdAndCaregiverIdAndStatus(
                elderlyId, userId, AssignmentStatus.ACTIVE);
    if (!isLegacyCoordinator && !isLegacyActiveCaregiver) {
      throw notFound();
    }
    return elderly;
  }

  public boolean hasActiveRole(UUID elderlyId, UUID userId, Role role) {
    if (membershipRepository == null) {
      return false;
    }
    return membershipRepository
        .findByElderlyIdAndUserIdAndStatus(elderlyId, userId, MembershipStatus.ACTIVE)
        .map(m -> m.hasRole(role))
        .orElse(false);
  }

  /** Requires an active CAREGIVER role in the care circle (including dual-role members). */
  public Elderly findCaregiverAccessibleBy(UUID elderlyId, UUID userId) {
    Elderly elderly = elderlyRepository.findById(elderlyId).orElseThrow(this::notFound);

    if (membershipRepository != null) {
      Optional<CareMembership> membershipOpt =
          membershipRepository.findByElderlyIdAndUserIdAndStatus(
              elderlyId, userId, MembershipStatus.ACTIVE);
      if (membershipOpt.isPresent()) {
        CareMembership membership = membershipOpt.get();
        if (membership.hasRole(Role.CAREGIVER)) {
          return elderly;
        }
        if (membership.hasRole(Role.FAMILY_COORDINATOR)) {
          throw new ResponseStatusException(
              HttpStatus.FORBIDDEN,
              "Solo los cuidadores activos pueden subir adjuntos a la bitácora");
        }
        throw notFound();
      }
      if (membershipRepository.findByElderlyIdAndUserId(elderlyId, userId).isPresent()) {
        throw notFound();
      }
    }

    if (assignmentRepository != null
        && assignmentRepository.existsByElderlyIdAndCaregiverIdAndStatus(
            elderlyId, userId, AssignmentStatus.ACTIVE)) {
      return elderly;
    }
    if (elderly.getFamilyCoordinator() != null
        && elderly.getFamilyCoordinator().getId() != null
        && elderly.getFamilyCoordinator().getId().equals(userId)) {
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN, "Solo los cuidadores activos pueden subir adjuntos a la bitácora");
    }
    throw notFound();
  }

  private Elderly requireCoordinator(Optional<Elderly> elderlyOpt, UUID userId) {
    Elderly elderly = elderlyOpt.orElseThrow(this::notFound);

    if (membershipRepository != null) {
      Optional<CareMembership> membershipOpt =
          membershipRepository.findByElderlyIdAndUserIdAndStatus(
              elderly.getId(), userId, MembershipStatus.ACTIVE);
      if (membershipOpt.isPresent()) {
        CareMembership membership = membershipOpt.get();
        if (membership.hasRole(Role.FAMILY_COORDINATOR)) {
          return elderly;
        }
        // Es miembro activo del círculo (ej. CAREGIVER), pero no tiene rol de coordinador
        throw forbidden();
      }
      if (membershipRepository.findByElderlyIdAndUserId(elderly.getId(), userId).isPresent()) {
        throw notFound();
      }
    }

    if (elderly.getFamilyCoordinator() != null
        && elderly.getFamilyCoordinator().getId() != null
        && elderly.getFamilyCoordinator().getId().equals(userId)) {
      return elderly;
    }
    if (assignmentRepository != null
        && assignmentRepository.existsByElderlyIdAndCaregiverIdAndStatus(
            elderly.getId(), userId, AssignmentStatus.ACTIVE)) {
      throw forbidden();
    }
    throw notFound();
  }

  private ResponseStatusException forbidden() {
    return new ResponseStatusException(
        HttpStatus.FORBIDDEN, "No tienes permisos de coordinación sobre este adulto mayor");
  }

  // 404 en lugar de 403 cuando no pertenece al círculo: no revelamos que existe en otra familia
  private ResponseStatusException notFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Adulto mayor no encontrado");
  }
}
