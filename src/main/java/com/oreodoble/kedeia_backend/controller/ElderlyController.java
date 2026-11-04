package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.elderly.ElderlyResponse;
import com.oreodoble.kedeia_backend.mapper.ElderlyMapper;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.model.enums.Role;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/elderlies")
@RequiredArgsConstructor
public class ElderlyController {

  private final ElderlyRepository repository;
  private final ElderlyMapper mapper;

  @GetMapping
  public ApiResponse<List<ElderlyResponse>> getElderlies(
      @AuthenticationPrincipal UserPrincipal principal) {
    List<Elderly> coordinated =
        repository.findAllByActiveMemberRoleOrderByFirstNameAsc(
            principal.getId(), Role.FAMILY_COORDINATOR.name());

    if (coordinated.isEmpty() && principal.getRole() != Role.FAMILY_COORDINATOR) {
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN, "No tienes adultos mayores con rol de coordinación");
    }

    return ApiResponse.ok(mapper.toResponseList(coordinated));
  }
}
