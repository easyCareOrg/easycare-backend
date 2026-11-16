package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.elderly.ElderlyResponse;
import com.oreodoble.easycare_backend.dto.elderly.UpdateElderlyRequest;
import com.oreodoble.easycare_backend.mapper.ElderlyMapper;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.ElderlyAccessService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/elderlies")
@RequiredArgsConstructor
public class ElderlyController {

  private final ElderlyRepository repository;
  private final ElderlyAccessService elderlyAccessService;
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

  @PutMapping("/{elderlyId}")
  @Transactional
  public ApiResponse<ElderlyResponse> updateElderly(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable UUID elderlyId,
      @Valid @RequestBody UpdateElderlyRequest request) {
    Elderly elderly = elderlyAccessService.findOwnedBy(elderlyId, principal.getId());
    elderly.setFirstName(request.firstName().trim());
    elderly.setLastName(request.lastName().trim());
    elderly.setBirthDate(request.birthDate());
    elderly.setBloodType(normalizeBloodType(request.bloodType()));
    elderly.setAllergies(blankToNull(request.allergies()));
    elderly.setSipNumber(blankToNull(request.sipNumber()));
    elderly.setPathologies(blankToNull(request.pathologies()));
    elderly.setDoctorName(blankToNull(request.doctorName()));
    elderly.setDoctorPhone(blankToNull(request.doctorPhone()));

    Elderly saved = repository.save(elderly);
    return ApiResponse.ok(mapper.toResponse(saved));
  }

  private static String normalizeBloodType(String bloodType) {
    if (bloodType == null || bloodType.isBlank()) {
      return null;
    }
    String trimmed = bloodType.trim();
    if ("No lo sé".equalsIgnoreCase(trimmed) || "unknown".equalsIgnoreCase(trimmed)) {
      return null;
    }
    return trimmed;
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }
}
