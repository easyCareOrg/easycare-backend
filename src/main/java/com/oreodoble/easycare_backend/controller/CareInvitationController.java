package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.onboarding.CreateInvitationRequest;
import com.oreodoble.easycare_backend.dto.onboarding.InvitationResponse;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.OnboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/elderlies/{elderlyId}/invitations")
@RequiredArgsConstructor
@Tag(name = "Invitations", description = "Invitaciones al círculo de cuidado")
public class CareInvitationController {

  private final OnboardingService onboardingService;

  @GetMapping
  @Operation(summary = "Listar invitaciones pendientes activas del círculo")
  public ApiResponse<List<InvitationResponse>> listPendingInvitations(
      @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID elderlyId) {
    return ApiResponse.ok(onboardingService.listPendingInvitations(elderlyId, principal.getId()));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Generar un código de invitación para el círculo")
  public ApiResponse<InvitationResponse> createInvitation(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable UUID elderlyId,
      @Valid @RequestBody CreateInvitationRequest request) {
    return ApiResponse.created(
        onboardingService.createInvitation(elderlyId, principal.getId(), request));
  }

  @DeleteMapping("/{invitationId}")
  @Operation(summary = "Cancelar una invitación pendiente del círculo")
  public ApiResponse<Void> revokeInvitation(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable UUID elderlyId,
      @PathVariable UUID invitationId) {
    onboardingService.revokeInvitation(elderlyId, invitationId, principal.getId());
    return ApiResponse.ok("Invitación cancelada", null);
  }
}
