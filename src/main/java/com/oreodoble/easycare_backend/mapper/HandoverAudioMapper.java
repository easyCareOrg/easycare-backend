package com.oreodoble.easycare_backend.mapper;

import com.oreodoble.easycare_backend.dto.handover.HandoverAudioResponse;
import com.oreodoble.easycare_backend.model.HandoverAudio;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface HandoverAudioMapper {

  @Mapping(target = "elderlyId", source = "elderly.id")
  @Mapping(target = "caregiverId", source = "caregiver.id")
  HandoverAudioResponse toResponse(HandoverAudio entity);
}
