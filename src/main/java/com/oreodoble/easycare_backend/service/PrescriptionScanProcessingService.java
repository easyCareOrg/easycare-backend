package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.PrescriptionScan;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanFailureCode;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.repository.PrescriptionScanRepository;
import com.oreodoble.easycare_backend.service.prescriptionscan.PrescriptionScanExtractionService;
import com.oreodoble.easycare_backend.service.prescriptionscan.PrescriptionScanMedicationDraft;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class PrescriptionScanProcessingService {

  private final PrescriptionScanRepository prescriptionScanRepository;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final PrescriptionScanExtractionService extractionService;
  private final PrescriptionScanSseService prescriptionScanSseService;
  private final TransactionTemplate transactionTemplate;

  @Async
  public void processAsync(UUID scanId) {
    try {
      String storedImageUrl =
          transactionTemplate.execute(
              status -> {
                PrescriptionScan scan = prescriptionScanRepository.findById(scanId).orElse(null);
                if (scan == null
                    || scan.getProcessingStatus() != PrescriptionScanProcessingStatus.UPLOADED) {
                  return null;
                }
                scan.setProcessingStatus(PrescriptionScanProcessingStatus.PROCESSING);
                scan.setFailureCode(null);
                scan.setFailureMessage(null);
                prescriptionScanRepository.save(scan);
                return scan.getImageUrl();
              });

      if (storedImageUrl == null) {
        return;
      }

      prescriptionScanSseService.publishStatusUpdate(scanId);

      String deliveryUrl = cloudinaryStorageService.toDeliveryUrl(storedImageUrl);

      transactionTemplate.executeWithoutResult(
          status -> {
            PrescriptionScan scan =
                prescriptionScanRepository
                    .findById(scanId)
                    .orElseThrow(
                        () ->
                            new IllegalStateException(
                                "Prescription scan no encontrado: " + scanId));
            scan.setProcessingStatus(PrescriptionScanProcessingStatus.EXTRACTING);
            prescriptionScanRepository.save(scan);
          });
      prescriptionScanSseService.publishStatusUpdate(scanId);

      List<PrescriptionScanMedicationDraft> drafts = runExtractionWithRetry(scanId, deliveryUrl);

      transactionTemplate.executeWithoutResult(
          status -> {
            PrescriptionScan scan =
                prescriptionScanRepository
                    .findById(scanId)
                    .orElseThrow(
                        () ->
                            new IllegalStateException(
                                "Prescription scan no encontrado: " + scanId));
            if (scan.getProcessingStatus() == PrescriptionScanProcessingStatus.EXTRACTING) {
              int itemCount = extractionService.persistDrafts(scan, drafts);
              scan.setProcessingStatus(PrescriptionScanProcessingStatus.COMPLETED);
              if (itemCount == 0) {
                scan.setFailureCode(PrescriptionScanFailureCode.UNREADABLE);
                scan.setFailureMessage(
                    "No se han podido leer medicamentos en la imagen. Prueba con una foto más nítida");
              } else {
                scan.setFailureCode(null);
                scan.setFailureMessage(null);
              }
              prescriptionScanRepository.save(scan);
            }
          });
      prescriptionScanSseService.publishStatusUpdate(scanId);
    } catch (Exception e) {
      log.error("Error procesando prescription scan {}", scanId, e);
      transactionTemplate.executeWithoutResult(
          status ->
              prescriptionScanRepository
                  .findById(scanId)
                  .ifPresent(
                      scan -> {
                        scan.setProcessingStatus(PrescriptionScanProcessingStatus.ERROR);
                        scan.setFailureCode(PrescriptionScanFailureCode.GROQ_ERROR);
                        scan.setFailureMessage(
                            "No se pudo procesar la imagen. Puedes reintentarlo.");
                        prescriptionScanRepository.save(scan);
                      }));
      prescriptionScanSseService.publishStatusUpdate(scanId);
    }
  }

  private List<PrescriptionScanMedicationDraft> runExtractionWithRetry(
      UUID scanId, String deliveryUrl) {
    int attempts = 0;
    Exception last = null;
    while (attempts < 2) {
      attempts++;
      try {
        List<PrescriptionScanMedicationDraft> drafts = extractionService.extractDrafts(deliveryUrl);
        return drafts == null ? List.of() : drafts;
      } catch (Exception e) {
        last = e;
        log.warn("Extraction attempt {} failed for prescription scan {}", attempts, scanId, e);
      }
    }
    throw new IllegalStateException(
        "Falló la extracción del escaneo tras reintentos: " + scanId, last);
  }
}
