package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.handover.HandoverAudioPlaybackUrlResponse;
import com.oreodoble.kedeia_backend.dto.handover.HandoverAudioResponse;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import com.oreodoble.kedeia_backend.service.HandoverAudioService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/handover-audios")
@RequiredArgsConstructor
public class HandoverAudioController {

  private final HandoverAudioService handoverAudioService;

  @PostMapping(path = "/{id}/audio", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ApiResponse<HandoverAudioResponse> uploadAudio(
      @PathVariable UUID id,
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestPart("file") MultipartFile file) {
    return ApiResponse.ok(handoverAudioService.uploadAudio(id, principal.getId(), file));
  }

  @GetMapping("/{id}/playback-url")
  public ApiResponse<HandoverAudioPlaybackUrlResponse> playbackUrl(
      @PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
    return ApiResponse.ok(handoverAudioService.getPlaybackUrl(id, principal.getId()));
  }
}
