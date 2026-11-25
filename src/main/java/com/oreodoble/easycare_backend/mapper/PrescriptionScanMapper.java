package com.oreodoble.easycare_backend.mapper;

import com.oreodoble.easycare_backend.dto.prescriptionscan.PrescriptionScanResponse;
import com.oreodoble.easycare_backend.model.PrescriptionScan;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PrescriptionScanMapper {

  @Mapping(target = "elderlyId", source = "elderly.id")
  @Mapping(target = "coordinatorId", source = "coordinator.id")
  PrescriptionScanResponse toResponse(PrescriptionScan entity);
}
