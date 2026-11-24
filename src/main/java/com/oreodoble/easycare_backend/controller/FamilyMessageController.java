package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.familychat.FamilyMessageMediaResponse;
import com.oreodoble.easycare_backend.dto.familychat.FamilyMessageMediaUrlResponse;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.FamilyMessageMediaService;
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
@RequestMapping("/api/family-messages")
@RequiredArgsConstructor
public class FamilyMessageController {

  private final FamilyMessageMediaService familyMessageMediaService;

  @PostMapping(path = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ApiResponse<FamilyMessageMediaResponse> uploadImage(
      @PathVariable UUID id,
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestPart("file") MultipartFile file) {
    return ApiResponse.ok(familyMessageMediaService.uploadImage(id, principal.getId(), file));
  }

  @GetMapping("/{id}/media-url")
  public ApiResponse<FamilyMessageMediaUrlResponse> mediaUrl(
      @PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
    return ApiResponse.ok(familyMessageMediaService.getMediaUrl(id, principal.getId()));
  }
}
