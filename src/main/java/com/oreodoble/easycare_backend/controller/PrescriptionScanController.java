package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.prescriptionscan.PrescriptionScanResponse;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.PrescriptionScanService;
import com.oreodoble.easycare_backend.service.PrescriptionScanSseService;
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
@RequestMapping("/api/prescription-scans")
@RequiredArgsConstructor
public class PrescriptionScanController {

  private final PrescriptionScanService prescriptionScanService;
  private final PrescriptionScanSseService prescriptionScanSseService;

  @PostMapping(path = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ApiResponse<PrescriptionScanResponse> uploadImage(
      @PathVariable UUID id,
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestPart("file") MultipartFile file,
      @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
    return ApiResponse.ok(
        prescriptionScanService.uploadImage(id, principal.getId(), file, acceptLanguage));
  }

  @PostMapping("/{id}/retry")
  public ApiResponse<PrescriptionScanResponse> retry(
      @PathVariable UUID id,
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
    return ApiResponse.ok(prescriptionScanService.retry(id, principal.getId(), acceptLanguage));
  }

  @PostMapping("/{id}/discard")
  public ApiResponse<Void> discard(
      @PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
    prescriptionScanService.discard(id, principal.getId());
    return ApiResponse.ok(null);
  }

  @GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter streamEvents(
      @AuthenticationPrincipal UserPrincipal principal, HttpServletResponse response) {
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
    response.setHeader("X-Accel-Buffering", "no");
    return prescriptionScanSseService.subscribe(principal.getId());
  }
}
