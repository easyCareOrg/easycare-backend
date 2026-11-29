package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.attachment.LogbookAttachmentDownloadUrlResponse;
import com.oreodoble.easycare_backend.dto.attachment.LogbookAttachmentResponse;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.LogbookAttachmentService;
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
@RequestMapping("/api/logbook-attachments")
@RequiredArgsConstructor
public class LogbookAttachmentController {

  private final LogbookAttachmentService logbookAttachmentService;

  @PostMapping(path = "/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ApiResponse<LogbookAttachmentResponse> uploadFile(
      @PathVariable UUID id,
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestPart("file") MultipartFile file) {
    return ApiResponse.ok(logbookAttachmentService.uploadFile(id, principal.getId(), file));
  }

  @GetMapping("/{id}/download-url")
  public ApiResponse<LogbookAttachmentDownloadUrlResponse> downloadUrl(
      @PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
    return ApiResponse.ok(logbookAttachmentService.getDownloadUrl(id, principal.getId()));
  }
}
