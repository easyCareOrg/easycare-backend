package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.daily_task.CreateDailyTaskRequest;
import com.oreodoble.kedeia_backend.dto.daily_task.DailyTaskResponse;
import com.oreodoble.kedeia_backend.dto.daily_task.UpdateDailyTaskRequest;
import com.oreodoble.kedeia_backend.dto.daily_task.UpdateTaskStatusRequest;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import com.oreodoble.kedeia_backend.service.DailyTaskService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/daily-tasks")
@RequiredArgsConstructor
@PreAuthorize("hasRole('FAMILY_COORDINATOR')")
public class DailyTaskController {

  private final DailyTaskService dailyTaskService;

  @GetMapping
  public ApiResponse<List<DailyTaskResponse>> findAll(
      @RequestParam UUID elderlyId,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date,
      @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.ok(dailyTaskService.findAll(elderlyId, date, user.getId()));
  }

  @GetMapping("/{id}")
  public ApiResponse<DailyTaskResponse> findById(
      @PathVariable UUID id, @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.ok(dailyTaskService.findById(id, user.getId()));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ApiResponse<DailyTaskResponse> create(
      @Valid @RequestBody CreateDailyTaskRequest request,
      @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.created(
        "Tarea diaria creada correctamente", dailyTaskService.create(request, user.getId()));
  }

  @PutMapping("/{id}")
  public ApiResponse<DailyTaskResponse> update(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateDailyTaskRequest request,
      @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.ok(
        "Tarea diaria actualizada correctamente",
        dailyTaskService.update(id, request, user.getId()));
  }

  @PatchMapping("/{id}/status")
  public ApiResponse<DailyTaskResponse> updateStatus(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateTaskStatusRequest request,
      @AuthenticationPrincipal UserPrincipal user) {
    return ApiResponse.ok(
        "Estado de la tarea actualizado correctamente",
        dailyTaskService.updateStatus(id, request, user.getId()));
  }

  @DeleteMapping("/{id}")
  public ApiResponse<Void> delete(
      @PathVariable UUID id, @AuthenticationPrincipal UserPrincipal user) {
    dailyTaskService.delete(id, user.getId());
    return ApiResponse.ok("Tarea diaria eliminada correctamente", null);
  }
}
