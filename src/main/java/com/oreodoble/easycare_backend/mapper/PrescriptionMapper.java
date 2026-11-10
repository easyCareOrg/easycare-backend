package com.oreodoble.easycare_backend.mapper;

import com.oreodoble.easycare_backend.dto.prescription.PrescriptionResponse;
import com.oreodoble.easycare_backend.model.Prescription;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PrescriptionMapper {

  @Mapping(target = "elderlyId", source = "elderly.id")
  @Mapping(target = "medicationId", source = "medication.id")
  @Mapping(target = "medicationName", source = "medication.name")
  @Mapping(target = "medicationFormat", source = "medication.format")
  PrescriptionResponse toResponse(Prescription entity);

  List<PrescriptionResponse> toResponseList(List<Prescription> entities);
}
