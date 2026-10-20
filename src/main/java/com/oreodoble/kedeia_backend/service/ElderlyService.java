package com.oreodoble.kedeia_backend.service;

import com.oreodoble.kedeia_backend.dto.elderly.ElderlyIdResponse;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ElderlyService {

  private final ElderlyRepository elderlyRepository;

  @Transactional(readOnly = true)
  public ElderlyIdResponse findIdForFamilyCoordinator(UUID familyCoordinatorId) {
    List<Elderly> elderlies =
        elderlyRepository.findAllByFamilyCoordinatorId(familyCoordinatorId);
    if (elderlies.isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND, "No hay una persona mayor asociada a este coordinador familiar");
    }
    if (elderlies.size() > 1) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT,
          "Hay varias personas mayores asociadas; selecciona una antes de continuar");
    }
    return new ElderlyIdResponse(elderlies.get(0).getId());
  }
}
