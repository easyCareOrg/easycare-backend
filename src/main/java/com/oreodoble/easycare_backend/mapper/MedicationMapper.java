package com.oreodoble.easycare_backend.mapper;

import com.oreodoble.easycare_backend.dto.medication.MedicationResponse;
import com.oreodoble.easycare_backend.model.Medication;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface MedicationMapper {

  @Mapping(target = "elderlyId", source = "elderly.id")
  MedicationResponse toResponse(Medication entity);

  List<MedicationResponse> toResponseList(List<Medication> entities);
}
