package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.medication.CreateMedicationRequest;
import com.oreodoble.kedeia_backend.dto.medication.MedicationResponse;
import com.oreodoble.kedeia_backend.mapper.MedicationMapper;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.Medication;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.repository.MedicationRepository;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import com.oreodoble.kedeia_backend.service.ElderlyAccessService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/elderlies/{elderlyId}/medications")
@RequiredArgsConstructor
@PreAuthorize("hasRole('FAMILY_COORDINATOR')")
public class MedicationController {

  private final MedicationRepository repository;
  private final ElderlyAccessService elderlyAccess;
  private final MedicationMapper mapper;

  @GetMapping
  public ApiResponse<List<MedicationResponse>> getMedications(
      @PathVariable UUID elderlyId, @AuthenticationPrincipal UserPrincipal principal) {
    elderlyAccess.findOwnedBy(elderlyId, principal.getId());
    return ApiResponse.ok(
        mapper.toResponseList(repository.findAllByElderlyIdOrderByNameAsc(elderlyId)));
  }

  @PostMapping
  public ResponseEntity<ApiResponse<MedicationResponse>> createMedication(
      @PathVariable UUID elderlyId,
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody CreateMedicationRequest request) {
    Elderly elderly = elderlyAccess.findOwnedBy(elderlyId, principal.getId());

    // Reenvío de la misma operación (id generado en cliente): devolvemos lo ya guardado
    var existing = repository.findById(request.id());
    if (existing.isPresent()) {
      if (!existing.get().getElderly().getId().equals(elderlyId)) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Identificador ya en uso");
      }
      return ResponseEntity.ok(ApiResponse.ok(mapper.toResponse(existing.get())));
    }

    Medication medication =
        Medication.builder()
            .elderly(elderly)
            .name(request.name())
            .activeIngredient(request.activeIngredient())
            .format(request.format())
            .build();
    medication.setId(request.id());

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(ApiResponse.created(mapper.toResponse(repository.save(medication))));
  }
}
