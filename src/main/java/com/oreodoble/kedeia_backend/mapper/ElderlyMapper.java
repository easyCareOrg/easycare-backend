package com.oreodoble.kedeia_backend.mapper;

import com.oreodoble.kedeia_backend.dto.elderly.ElderlyResponse;
import com.oreodoble.kedeia_backend.model.Elderly;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ElderlyMapper {

  ElderlyResponse toResponse(Elderly entity);

  List<ElderlyResponse> toResponseList(List<Elderly> entities);
}
