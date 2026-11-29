package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.handover.HandoverAudioPlaybackUrlResponse;
import com.oreodoble.easycare_backend.dto.handover.HandoverAudioResponse;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.HandoverAudioService;
import com.oreodoble.easycare_backend.service.HandoverAudioSseService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/handover-audios")
@RequiredArgsConstructor
public class HandoverAudioController {

  private final HandoverAudioService handoverAudioService;
  private final HandoverAudioSseService handoverAudioSseService;

  @PostMapping(path = "/{id}/audio", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ApiResponse<HandoverAudioResponse> uploadAudio(
      @PathVariable UUID id,
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestPart("file") MultipartFile file,
      @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
    return ApiResponse.ok(
        handoverAudioService.uploadAudio(id, principal.getId(), file, acceptLanguage));
  }

  @GetMapping("/{id}/playback-url")
  public ApiResponse<HandoverAudioPlaybackUrlResponse> playbackUrl(
      @PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
    return ApiResponse.ok(handoverAudioService.getPlaybackUrl(id, principal.getId()));
  }

  @GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter streamEvents(
      @AuthenticationPrincipal UserPrincipal principal, HttpServletResponse response) {
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
    response.setHeader("X-Accel-Buffering", "no");
    return handoverAudioSseService.subscribe(principal.getId());
  }
}
