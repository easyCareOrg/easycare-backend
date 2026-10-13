package com.oreodoble.kedeia_backend.service;

import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.enums.AssignmentStatus;
import com.oreodoble.kedeia_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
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

  // 404 en lugar de 403: no revelamos que el adulto mayor existe en otra familia
  public Elderly findOwnedBy(UUID elderlyId, UUID coordinatorId) {
    return elderlyRepository
        .findById(elderlyId)
        .filter(elderly -> elderly.getFamilyCoordinator().getId().equals(coordinatorId))
        .orElseThrow(
            () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Adulto mayor no encontrado"));
  }

  // Responsable de la familia o cuidador con asignación activa
  public Elderly findAccessibleBy(UUID elderlyId, UUID userId) {
    Elderly elderly =
        elderlyRepository
            .findById(elderlyId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Adulto mayor no encontrado"));

    boolean isCoordinator = elderly.getFamilyCoordinator().getId().equals(userId);
    boolean isActiveCaregiver =
        assignmentRepository.existsByElderlyIdAndCaregiverIdAndStatus(
            elderlyId, userId, AssignmentStatus.ACTIVE);
    if (!isCoordinator && !isActiveCaregiver) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Adulto mayor no encontrado");
    }
    return elderly;
  }
}
