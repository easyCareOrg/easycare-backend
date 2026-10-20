package com.oreodoble.kedeia_backend.service;

import com.oreodoble.kedeia_backend.dto.routine.CreateRoutineRequest;
import com.oreodoble.kedeia_backend.dto.routine.RoutineResponse;
import com.oreodoble.kedeia_backend.dto.routine.UpdateRoutineRequest;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.Routine;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import com.oreodoble.kedeia_backend.repository.RoutineRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class RoutineService {

  private final RoutineRepository routineRepository;
  private final ElderlyRepository elderlyRepository;

  @Transactional(readOnly = true)
  public List<RoutineResponse> findAll(UUID elderlyId, UUID familyCoordinatorId) {
    ensureCoordinatorOwnsElderly(elderlyId, familyCoordinatorId);
    return routineRepository.findAllByElderlyIdOrderByScheduledTimeAsc(elderlyId).stream()
        .map(this::toResponse)
        .toList();
  }

  @Transactional
  public RoutineResponse create(CreateRoutineRequest request, UUID familyCoordinatorId) {
    Elderly elderly = ensureCoordinatorOwnsElderly(request.elderlyId(), familyCoordinatorId);
    Routine routine =
        Routine.builder()
            .elderly(elderly)
            .title(request.title().trim())
            .description(request.description())
            .recurrence(request.recurrence())
            .scheduledTime(request.scheduledTime())
            .build();
    return toResponse(routineRepository.save(routine));
  }

  @Transactional
  public RoutineResponse update(
      UUID id, UpdateRoutineRequest request, UUID familyCoordinatorId) {
    Elderly elderly = ensureCoordinatorOwnsElderly(request.elderlyId(), familyCoordinatorId);
    Routine routine =
        routineRepository
            .findById(id)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rutina no encontrada"));
    if (!routine.getElderly().getId().equals(elderly.getId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "La rutina no pertenece a la persona mayor indicada");
    }

    routine.setTitle(request.title().trim());
    routine.setDescription(request.description());
    routine.setRecurrence(request.recurrence());
    routine.setScheduledTime(request.scheduledTime());
    return toResponse(routineRepository.save(routine));
  }

  @Transactional
  public void delete(UUID id, UUID elderlyId, UUID familyCoordinatorId) {
    Elderly elderly = ensureCoordinatorOwnsElderly(elderlyId, familyCoordinatorId);
    Routine routine =
        routineRepository
            .findById(id)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rutina no encontrada"));
    if (!routine.getElderly().getId().equals(elderly.getId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "La rutina no pertenece a la persona mayor indicada");
    }
    routineRepository.delete(routine);
  }

  private Elderly ensureCoordinatorOwnsElderly(UUID elderlyId, UUID familyCoordinatorId) {
    return elderlyRepository
        .findByIdAndFamilyCoordinatorId(elderlyId, familyCoordinatorId)
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Persona mayor no encontrada para este coordinador"));
  }

  private RoutineResponse toResponse(Routine routine) {
    return new RoutineResponse(
        routine.getId(),
        routine.getElderly().getId(),
        routine.getTitle(),
        routine.getDescription(),
        routine.getRecurrence(),
        routine.getScheduledTime());
  }
}
