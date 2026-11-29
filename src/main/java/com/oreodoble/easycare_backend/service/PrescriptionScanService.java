package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.dto.prescriptionscan.PrescriptionScanResponse;
import com.oreodoble.easycare_backend.mapper.PrescriptionScanMapper;
import com.oreodoble.easycare_backend.model.PrescriptionScan;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanUrlType;
import com.oreodoble.easycare_backend.repository.PrescriptionScanItemRepository;
import com.oreodoble.easycare_backend.repository.PrescriptionScanRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class PrescriptionScanService {

  private final PrescriptionScanRepository prescriptionScanRepository;
  private final PrescriptionScanItemRepository prescriptionScanItemRepository;
  private final ElderlyAccessService elderlyAccessService;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final PrescriptionScanProcessingService prescriptionScanProcessingService;
  private final PrescriptionScanSseService prescriptionScanSseService;
  private final PrescriptionScanMapper prescriptionScanMapper;

  @Transactional
  public PrescriptionScanResponse uploadImage(UUID scanId, UUID userId, MultipartFile file) {
    return uploadImage(scanId, userId, file, null);
  }

  @Transactional
  public PrescriptionScanResponse uploadImage(
      UUID scanId, UUID userId, MultipartFile file, String acceptLanguage) {
    PrescriptionScan scan = requireOwnedScan(scanId, userId);

    String cloudinaryRef =
        cloudinaryStorageService.uploadPrescriptionScanImage(
            file, scan.getElderly().getId(), scan.getId());

    scan.setImageUrl(cloudinaryRef);
    scan.setUrlType(PrescriptionScanUrlType.REMOTE);
    scan.setProcessingStatus(PrescriptionScanProcessingStatus.UPLOADED);
    scan.setFailureCode(null);
    scan.setFailureMessage(null);
    PrescriptionScan saved = prescriptionScanRepository.save(scan);

    enqueueProcessingAfterCommit(
        saved.getId(), SupportedLanguage.fromAcceptLanguage(acceptLanguage));
    return toClientResponse(saved);
  }

  @Transactional
  public PrescriptionScanResponse retry(UUID scanId, UUID userId) {
    return retry(scanId, userId, null);
  }

  @Transactional
  public PrescriptionScanResponse retry(UUID scanId, UUID userId, String acceptLanguage) {
    PrescriptionScan scan = requireOwnedScan(scanId, userId);

    if (scan.getProcessingStatus() != PrescriptionScanProcessingStatus.ERROR) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Solo se puede reintentar un escaneo en estado ERROR");
    }
    if (scan.getUrlType() != PrescriptionScanUrlType.REMOTE
        || scan.getImageUrl() == null
        || !CloudinaryStorageService.isCloudinaryRef(scan.getImageUrl())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "No hay imagen remota para reintentar; vuelve a subir la foto");
    }

    scan.setProcessingStatus(PrescriptionScanProcessingStatus.UPLOADED);
    scan.setFailureCode(null);
    scan.setFailureMessage(null);
    PrescriptionScan saved = prescriptionScanRepository.save(scan);

    enqueueProcessingAfterCommit(
        saved.getId(), SupportedLanguage.fromAcceptLanguage(acceptLanguage));
    return toClientResponse(saved);
  }

  @Transactional
  public void discard(UUID scanId, UUID userId) {
    PrescriptionScan scan = requireOwnedScan(scanId, userId);
    destroyImageBestEffort(scan);
    prescriptionScanItemRepository.softDeleteByPrescriptionScanId(scan.getId());
    scan.setDeletedAt(LocalDateTime.now());
    scan.setImageUrl("pending://deleted");
    scan.setUrlType(PrescriptionScanUrlType.LOCAL);
    prescriptionScanRepository.save(scan);
  }

  /** Best-effort Cloudinary destroy used by sync soft-delete / finalize hooks. */
  public void destroyImageBestEffort(UUID scanId) {
    prescriptionScanRepository.findById(scanId).ifPresent(this::destroyImageBestEffort);
  }

  public void destroyImageBestEffort(PrescriptionScan scan) {
    if (scan == null || scan.getImageUrl() == null) {
      return;
    }
    cloudinaryStorageService.destroyRef(scan.getImageUrl());
  }

  /**
   * After review: if every live item is CONFIRMED or DISMISSED, wipe the ephemeral image (RGPD).
   */
  @Transactional
  public void destroyImageIfReviewComplete(UUID scanId) {
    PrescriptionScan scan = prescriptionScanRepository.findById(scanId).orElse(null);
    if (scan == null) {
      return;
    }
    var items =
        prescriptionScanItemRepository.findAllByPrescriptionScanIdAndDeletedAtIsNull(scanId);
    if (items.isEmpty()) {
      return;
    }
    boolean allResolved =
        items.stream()
            .allMatch(
                i ->
                    i.getStatus()
                            == com.oreodoble.easycare_backend.model.enums.PrescriptionScanItemStatus
                                .CONFIRMED
                        || i.getStatus()
                            == com.oreodoble.easycare_backend.model.enums.PrescriptionScanItemStatus
                                .DISMISSED);
    if (!allResolved) {
      return;
    }
    destroyImageBestEffort(scan);
    scan.setImageUrl("pending://deleted");
    scan.setUrlType(PrescriptionScanUrlType.LOCAL);
    prescriptionScanRepository.save(scan);
  }

  PrescriptionScanResponse toClientResponse(PrescriptionScan scan) {
    PrescriptionScanResponse mapped = prescriptionScanMapper.toResponse(scan);
    return new PrescriptionScanResponse(
        mapped.id(),
        mapped.elderlyId(),
        mapped.coordinatorId(),
        cloudinaryStorageService.toDeliveryUrlOrPassthrough(scan.getImageUrl()),
        mapped.urlType(),
        mapped.processingStatus(),
        mapped.failureCode(),
        mapped.failureMessage(),
        mapped.scannedAt(),
        mapped.createdAt(),
        mapped.updatedAt());
  }

  private PrescriptionScan requireOwnedScan(UUID scanId, UUID userId) {
    PrescriptionScan scan =
        prescriptionScanRepository
            .findById(scanId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Escaneo de receta no encontrado"));
    elderlyAccessService.findOwnedBy(scan.getElderly().getId(), userId);
    return scan;
  }

  private void enqueueProcessingAfterCommit(UUID scanId, SupportedLanguage language) {
    Runnable trigger =
        () -> {
          prescriptionScanSseService.publishStatusUpdate(scanId);
          if (language == null) {
            prescriptionScanProcessingService.processAsync(scanId);
          } else {
            prescriptionScanProcessingService.processAsync(scanId, language);
          }
        };
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      trigger.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            trigger.run();
          }
        });
  }
}
