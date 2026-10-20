package com.oreodoble.kedeia_backend.mapper;

import com.oreodoble.kedeia_backend.dto.daily_task.DailyTaskResponse;
import com.oreodoble.kedeia_backend.model.DailyTask;
import com.oreodoble.kedeia_backend.model.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

@Mapper(componentModel = "spring")
public interface DailyTaskMapper {

  @Mapping(target = "elderlyId", source = "elderly.id")
  @Mapping(target = "routineId", source = "routine.id")
  @Mapping(target = "routineTitle", source = "routine.title")
  @Mapping(target = "routineDescription", source = "routine.description")
  @Mapping(target = "scheduledTime", source = "routine.scheduledTime")
  @Mapping(target = "recurrence", source = "routine.recurrence")
  @Mapping(target = "caregiverId", source = "caregiver.id")
  @Mapping(target = "caregiverName", source = "caregiver", qualifiedByName = "fullName")
  DailyTaskResponse toResponse(DailyTask entity);

  @Named("fullName")
  default String fullName(User user) {
    return user == null ? null : (user.getFirstName() + " " + user.getLastName()).trim();
  }
}
