package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.medication.CreateMedicationRequest;
import com.oreodoble.easycare_backend.dto.medication.MedicationResponse;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.MedicationService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/elderlies/{elderlyId}/medications")
@RequiredArgsConstructor
public class MedicationController {

  private final MedicationService service;

  @GetMapping
  public ApiResponse<List<MedicationResponse>> getMedications(
      @PathVariable UUID elderlyId, @AuthenticationPrincipal UserPrincipal principal) {
    return ApiResponse.ok(service.findAll(elderlyId, principal.getId()));
  }

  @PostMapping
  public ResponseEntity<ApiResponse<MedicationResponse>> createMedication(
      @PathVariable UUID elderlyId,
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody CreateMedicationRequest request) {
    return service.create(elderlyId, principal.getId(), request).toResponseEntity();
  }
}
