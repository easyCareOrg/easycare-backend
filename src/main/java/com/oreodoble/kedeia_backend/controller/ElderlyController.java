package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.elderly.ElderlyResponse;
import com.oreodoble.kedeia_backend.mapper.ElderlyMapper;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/elderlies")
@RequiredArgsConstructor
@PreAuthorize("hasRole('FAMILY_COORDINATOR')")
public class ElderlyController {

  private final ElderlyRepository repository;
  private final ElderlyMapper mapper;

  @GetMapping
  public ApiResponse<List<ElderlyResponse>> getElderlies(
      @AuthenticationPrincipal UserPrincipal principal) {
    return ApiResponse.ok(
        mapper.toResponseList(
            repository.findAllByFamilyCoordinatorIdOrderByFirstNameAsc(principal.getId())));
  }
}
