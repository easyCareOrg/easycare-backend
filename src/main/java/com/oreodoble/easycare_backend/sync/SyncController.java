package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.sync.dto.PullRequest;
import com.oreodoble.easycare_backend.sync.dto.PullResponse;
import com.oreodoble.easycare_backend.sync.dto.PushRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sync")
@RequiredArgsConstructor
public class SyncController {

  private final SyncService syncService;

  @PostMapping("/pull")
  public ApiResponse<PullResponse> pull(
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestBody(required = false) PullRequest request) {
    Long lastPulledAt = request != null ? request.getLastPulledAt() : null;
    return ApiResponse.ok(syncService.pull(principal, lastPulledAt));
  }

  @PostMapping("/push")
  public ApiResponse<Void> push(
      @AuthenticationPrincipal UserPrincipal principal, @RequestBody PushRequest request) {
    syncService.push(principal, request);
    return ApiResponse.ok("Push aplicado", null);
  }
}
