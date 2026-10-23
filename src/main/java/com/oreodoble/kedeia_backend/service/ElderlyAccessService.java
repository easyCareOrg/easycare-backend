package com.oreodoble.kedeia_backend.service;

import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.enums.AssignmentStatus;
import com.oreodoble.kedeia_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ElderlyAccessService {

  private final ElderlyRepository elderlyRepository;
  private final CaregiverAssignmentRepository assignmentRepository;

  public Elderly findOwnedBy(UUID elderlyId, UUID coordinatorId) {
    return requireOwner(elderlyRepository.findById(elderlyId), coordinatorId);
  }

  // Bloquea la fila del adulto mayor hasta el fin de la transacción: dos reintentos simultáneos
  // de la misma alta se ejecutan en serie y el segundo encuentra el registro ya creado
  public Elderly lockOwnedBy(UUID elderlyId, UUID coordinatorId) {
    return requireOwner(elderlyRepository.findLockedById(elderlyId), coordinatorId);
  }

  // Responsable de la familia o cuidador con asignación activa
  public Elderly findAccessibleBy(UUID elderlyId, UUID userId) {
    Elderly elderly = elderlyRepository.findById(elderlyId).orElseThrow(this::notFound);

    boolean isCoordinator = elderly.getFamilyCoordinator().getId().equals(userId);
    boolean isActiveCaregiver =
        assignmentRepository.existsByElderlyIdAndCaregiverIdAndStatus(
            elderlyId, userId, AssignmentStatus.ACTIVE);
    if (!isCoordinator && !isActiveCaregiver) {
      throw notFound();
    }
    return elderly;
  }

  private Elderly requireOwner(Optional<Elderly> elderly, UUID coordinatorId) {
    return elderly
        .filter(e -> e.getFamilyCoordinator().getId().equals(coordinatorId))
        .orElseThrow(this::notFound);
  }

  // 404 en lugar de 403: no revelamos que el adulto mayor existe en otra familia
  private ResponseStatusException notFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Adulto mayor no encontrado");
  }
}
