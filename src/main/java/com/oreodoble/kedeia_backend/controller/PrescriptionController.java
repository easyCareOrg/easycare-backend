package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.prescription.CreatePrescriptionRequest;
import com.oreodoble.kedeia_backend.dto.prescription.PrescriptionResponse;
import com.oreodoble.kedeia_backend.dto.prescription.UpdatePrescriptionRequest;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import com.oreodoble.kedeia_backend.service.PrescriptionService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/elderlies/{elderlyId}/prescriptions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('FAMILY_COORDINATOR')")
public class PrescriptionController {

  private final PrescriptionService service;

  @GetMapping
  public ApiResponse<List<PrescriptionResponse>> getPrescriptions(
      @PathVariable UUID elderlyId, @AuthenticationPrincipal UserPrincipal principal) {
    return ApiResponse.ok(service.findAll(elderlyId, principal.getId()));
  }

  @PostMapping
  public ResponseEntity<ApiResponse<PrescriptionResponse>> createPrescription(
      @PathVariable UUID elderlyId,
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody CreatePrescriptionRequest request) {
    return service.create(elderlyId, principal.getId(), request).toResponseEntity();
  }

  @PutMapping("/{prescriptionId}")
  public ApiResponse<PrescriptionResponse> updatePrescription(
      @PathVariable UUID elderlyId,
      @PathVariable UUID prescriptionId,
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody UpdatePrescriptionRequest request) {
    return ApiResponse.ok(service.update(elderlyId, principal.getId(), prescriptionId, request));
  }

  @DeleteMapping("/{prescriptionId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deletePrescription(
      @PathVariable UUID elderlyId,
      @PathVariable UUID prescriptionId,
      @AuthenticationPrincipal UserPrincipal principal) {
    service.delete(elderlyId, principal.getId(), prescriptionId);
  }
}
