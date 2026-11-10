package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.onboarding.AcceptInvitationRequest;
import com.oreodoble.easycare_backend.dto.onboarding.CreateCircleRequest;
import com.oreodoble.easycare_backend.dto.onboarding.OnboardingCircleResponse;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.OnboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/onboarding")
@RequiredArgsConstructor
@Tag(name = "Onboarding", description = "Creación de círculo familiar y aceptación de invitaciones")
public class OnboardingController {

  private final OnboardingService onboardingService;

  @PostMapping("/create-circle")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Crear el círculo de cuidado del adulto mayor y completar onboarding")
  public ApiResponse<OnboardingCircleResponse> createCircle(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody CreateCircleRequest request) {
    return ApiResponse.created(onboardingService.createCircle(principal.getId(), request));
  }

  @PostMapping("/accept-invitation")
  @Operation(summary = "Unirse a un círculo existente con un código de invitación")
  public ApiResponse<OnboardingCircleResponse> acceptInvitation(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody AcceptInvitationRequest request) {
    return ApiResponse.ok(onboardingService.acceptInvitation(principal.getId(), request));
  }

  @DeleteMapping("/account")
  @Operation(summary = "Eliminar la cuenta actual y sus datos asociados (pruebas de onboarding)")
  public ApiResponse<Void> deleteAccount(@AuthenticationPrincipal UserPrincipal principal) {
    onboardingService.deleteAccount(principal.getId());
    return ApiResponse.ok("Cuenta eliminada correctamente", null);
  }
}
