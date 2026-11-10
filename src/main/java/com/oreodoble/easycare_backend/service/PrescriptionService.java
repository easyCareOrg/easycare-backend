package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.dto.prescription.CreatePrescriptionRequest;
import com.oreodoble.easycare_backend.dto.prescription.PrescriptionResponse;
import com.oreodoble.easycare_backend.dto.prescription.UpdatePrescriptionRequest;
import com.oreodoble.easycare_backend.mapper.PrescriptionMapper;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.payload.Creation;
import com.oreodoble.easycare_backend.repository.IdempotentInsertRepository;
import com.oreodoble.easycare_backend.repository.MedicationRepository;
import com.oreodoble.easycare_backend.repository.PrescriptionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class PrescriptionService {

  private final PrescriptionRepository repository;
  private final MedicationRepository medicationRepository;
  private final IdempotentInsertRepository idempotentInsert;
  private final ElderlyAccessService elderlyAccess;
  private final PrescriptionMapper mapper;

  @Transactional(readOnly = true)
  public List<PrescriptionResponse> findAll(UUID elderlyId, UUID coordinatorId) {
    elderlyAccess.findOwnedBy(elderlyId, coordinatorId);
    return mapper.toResponseList(repository.findAllByElderlyIdOrderByIntakeTimeAsc(elderlyId));
  }

  @Transactional
  public Creation<PrescriptionResponse> create(
      UUID elderlyId, UUID coordinatorId, CreatePrescriptionRequest request) {
    Elderly elderly = elderlyAccess.lockOwnedBy(elderlyId, coordinatorId);
    return idempotentInsert
        .insertIfAbsent(
            Prescription.class,
            request.id(),
            elderlyId,
            Prescription::getElderly,
            () ->
                Prescription.builder()
                    .elderly(elderly)
                    .medication(findMedicationOf(elderlyId, request.medicationId()))
                    .doseAmount(request.doseAmount())
                    .doseUnit(request.doseUnit())
                    .frequencyHours(request.frequencyHours())
                    .intakeTime(request.intakeTime())
                    .startDate(request.startDate())
                    .endDate(request.endDate())
                    .instructions(request.instructions())
                    .build())
        .map(mapper::toResponse);
  }

  @Transactional
  public PrescriptionResponse update(
      UUID elderlyId, UUID coordinatorId, UUID prescriptionId, UpdatePrescriptionRequest request) {
    elderlyAccess.lockOwnedBy(elderlyId, coordinatorId);
    Prescription prescription = findPrescriptionOf(elderlyId, prescriptionId);
    prescription.setMedication(findMedicationOf(elderlyId, request.medicationId()));
    prescription.setDoseAmount(request.doseAmount());
    prescription.setDoseUnit(request.doseUnit());
    prescription.setFrequencyHours(request.frequencyHours());
    prescription.setIntakeTime(request.intakeTime());
    prescription.setStartDate(request.startDate());
    prescription.setEndDate(request.endDate());
    prescription.setInstructions(request.instructions());
    return mapper.toResponse(prescription);
  }

  // No se usa repository.delete(): el @SQLDelete no actualiza updated_at y el pull de /sync
  // no enviaría la baja a los móviles
  @Transactional
  public void delete(UUID elderlyId, UUID coordinatorId, UUID prescriptionId) {
    elderlyAccess.lockOwnedBy(elderlyId, coordinatorId);
    findPrescriptionOf(elderlyId, prescriptionId).setDeletedAt(LocalDateTime.now());
  }

  private Prescription findPrescriptionOf(UUID elderlyId, UUID prescriptionId) {
    return repository
        .findById(prescriptionId)
        .filter(p -> p.getElderly().getId().equals(elderlyId))
        .orElseThrow(
            () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pauta no encontrada"));
  }

  // Un medicamento de otro adulto mayor no es válido aunque el id exista
  private Medication findMedicationOf(UUID elderlyId, UUID medicationId) {
    return medicationRepository
        .findById(medicationId)
        .filter(m -> m.getElderly().getId().equals(elderlyId))
        .orElseThrow(
            () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicamento no encontrado"));
  }
}
