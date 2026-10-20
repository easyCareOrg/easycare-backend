package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.routine.CreateRoutineRequest;
import com.oreodoble.kedeia_backend.dto.routine.RoutineResponse;
import com.oreodoble.kedeia_backend.dto.routine.UpdateRoutineRequest;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import com.oreodoble.kedeia_backend.service.RoutineService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/routines")
@RequiredArgsConstructor
@PreAuthorize("hasRole('FAMILY_COORDINATOR')")
public class RoutineController {

  private final RoutineService routineService;

  @GetMapping
  public ApiResponse<List<RoutineResponse>> findAll(
      @RequestParam UUID elderlyId, @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.ok(routineService.findAll(elderlyId, user.getId()));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ApiResponse<RoutineResponse> create(
      @Valid @RequestBody CreateRoutineRequest request,
      @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.created(
        "Rutina creada correctamente", routineService.create(request, user.getId()));
  }

  @PutMapping("/{id}")
  public ApiResponse<RoutineResponse> update(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateRoutineRequest request,
      @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.ok(
        "Rutina actualizada correctamente", routineService.update(id, request, user.getId()));
  }

  @DeleteMapping("/{id}")
  public ApiResponse<Void> delete(
      @PathVariable UUID id,
      @RequestParam UUID elderlyId,
      @AuthenticationPrincipal UserPrincipal user) {
    routineService.delete(id, elderlyId, user.getId());
    return ApiResponse.ok("Rutina eliminada correctamente", null);
  }
}
