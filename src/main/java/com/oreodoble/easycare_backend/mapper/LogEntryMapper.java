package com.oreodoble.easycare_backend.mapper;

import com.oreodoble.easycare_backend.dto.log.CreateLogEntryRequest;
import com.oreodoble.easycare_backend.dto.log.LogEntryResponse;
import com.oreodoble.easycare_backend.model.LogEntry;
import java.util.List;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface LogEntryMapper {

  @Mapping(target = "elderlyId", source = "elderly.id")
  @Mapping(target = "caregiverId", source = "caregiver.id")
  LogEntryResponse toResponse(LogEntry entity);

  List<LogEntryResponse> toResponseList(List<LogEntry> entities);

  @BeanMapping(builder = @Builder(disableBuilder = true))
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  @Mapping(target = "deletedAt", ignore = true)
  @Mapping(target = "createdBy", ignore = true)
  @Mapping(target = "updatedBy", ignore = true)
  @Mapping(target = "elderly", ignore = true)
  @Mapping(target = "caregiver", ignore = true)
  LogEntry toEntity(CreateLogEntryRequest request);
}
