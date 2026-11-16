package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.device.RegisterPushTokenRequest;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.DevicePushTokenService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/devices/push-token")
@RequiredArgsConstructor
public class DevicePushTokenController {

  private final DevicePushTokenService service;

  @PostMapping
  public ApiResponse<Void> register(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody RegisterPushTokenRequest request) {
    service.register(principal.getId(), request.expoPushToken(), request.platform());
    return ApiResponse.ok(null);
  }

  @DeleteMapping
  public ApiResponse<Void> unregister(
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestParam("token") String token) {
    service.unregister(principal.getId(), token);
    return ApiResponse.ok(null);
  }
}
