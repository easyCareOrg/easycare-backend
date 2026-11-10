package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.dto.medication.CreateMedicationRequest;
import com.oreodoble.easycare_backend.dto.medication.MedicationResponse;
import com.oreodoble.easycare_backend.mapper.MedicationMapper;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.payload.Creation;
import com.oreodoble.easycare_backend.repository.IdempotentInsertRepository;
import com.oreodoble.easycare_backend.repository.MedicationRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MedicationService {

  private final MedicationRepository repository;
  private final IdempotentInsertRepository idempotentInsert;
  private final ElderlyAccessService elderlyAccess;
  private final MedicationMapper mapper;

  @Transactional(readOnly = true)
  public List<MedicationResponse> findAll(UUID elderlyId, UUID coordinatorId) {
    elderlyAccess.findOwnedBy(elderlyId, coordinatorId);
    return mapper.toResponseList(repository.findAllByElderlyIdOrderByNameAsc(elderlyId));
  }

  @Transactional
  public Creation<MedicationResponse> create(
      UUID elderlyId, UUID coordinatorId, CreateMedicationRequest request) {
    Elderly elderly = elderlyAccess.lockOwnedBy(elderlyId, coordinatorId);
    return idempotentInsert
        .insertIfAbsent(
            Medication.class,
            request.id(),
            elderlyId,
            Medication::getElderly,
            () ->
                Medication.builder()
                    .elderly(elderly)
                    .name(request.name())
                    .activeIngredient(request.activeIngredient())
                    .format(request.format())
                    .build())
        .map(mapper::toResponse);
  }
}
