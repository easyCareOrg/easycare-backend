package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.elderly.FamilyCoordinatorResponse;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import com.oreodoble.kedeia_backend.service.ElderlyService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/elderly")
@RequiredArgsConstructor
public class ElderlyController {

  private final ElderlyService elderlyService;

  /** Datos del coordinador autenticado y la persona mayor a su cargo. */
  @GetMapping("/family-coordinator")
  @PreAuthorize("hasRole('FAMILY_COORDINATOR')")
  public ApiResponse<FamilyCoordinatorResponse> findForFamilyCoordinator(
      @AuthenticationPrincipal UserPrincipal user) {
    UUID elderlyId = elderlyService.findIdForFamilyCoordinator(user.getId()).elderlyId();
    return ApiResponse.ok(
        new FamilyCoordinatorResponse(
            user.getId(),
            user.getFirstName(),
            user.getLastName(),
            user.getEmail(),
            user.getRole(),
            elderlyId));
  }
}
