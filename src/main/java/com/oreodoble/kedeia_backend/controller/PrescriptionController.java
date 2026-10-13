package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.prescription.CreatePrescriptionRequest;
import com.oreodoble.kedeia_backend.dto.prescription.PrescriptionResponse;
import com.oreodoble.kedeia_backend.mapper.PrescriptionMapper;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.Medication;
import com.oreodoble.kedeia_backend.model.Prescription;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.repository.MedicationRepository;
import com.oreodoble.kedeia_backend.repository.PrescriptionRepository;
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
@RequestMapping("/api/elderlies/{elderlyId}/prescriptions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('FAMILY_COORDINATOR')")
public class PrescriptionController {

  private final PrescriptionRepository repository;
  private final MedicationRepository medicationRepository;
  private final ElderlyAccessService elderlyAccess;
  private final PrescriptionMapper mapper;

  @GetMapping
  public ApiResponse<List<PrescriptionResponse>> getPrescriptions(
      @PathVariable UUID elderlyId, @AuthenticationPrincipal UserPrincipal principal) {
    elderlyAccess.findOwnedBy(elderlyId, principal.getId());
    return ApiResponse.ok(
        mapper.toResponseList(repository.findAllByElderlyIdOrderByIntakeTimeAsc(elderlyId)));
  }

  @PostMapping
  public ResponseEntity<ApiResponse<PrescriptionResponse>> createPrescription(
      @PathVariable UUID elderlyId,
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody CreatePrescriptionRequest request) {
    Elderly elderly = elderlyAccess.findOwnedBy(elderlyId, principal.getId());

    // Reenvío de la misma operación (id generado en cliente): devolvemos lo ya guardado
    var existing = repository.findById(request.id());
    if (existing.isPresent()) {
      if (!existing.get().getElderly().getId().equals(elderlyId)) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Identificador ya en uso");
      }
      return ResponseEntity.ok(ApiResponse.ok(mapper.toResponse(existing.get())));
    }

    // Un medicamento de otro adulto mayor no es válido aunque el id exista
    Medication medication =
        medicationRepository
            .findById(request.medicationId())
            .filter(m -> m.getElderly().getId().equals(elderlyId))
            .orElseThrow(
                () ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicamento no encontrado"));

    Prescription prescription =
        Prescription.builder()
            .elderly(elderly)
            .medication(medication)
            .doseAmount(request.doseAmount())
            .doseUnit(request.doseUnit())
            .frequencyHours(request.frequencyHours())
            .intakeTime(request.intakeTime())
            .startDate(request.startDate())
            .instructions(request.instructions())
            .build();
    prescription.setId(request.id());

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(ApiResponse.created(mapper.toResponse(repository.save(prescription))));
  }
}
