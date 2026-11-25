package com.oreodoble.easycare_backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.PrescriptionScan;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanFailureCode;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanUrlType;
import com.oreodoble.easycare_backend.repository.PrescriptionScanRepository;
import com.oreodoble.easycare_backend.service.prescriptionscan.PrescriptionScanExtractionService;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class PrescriptionScanProcessingServiceTest {

  @Mock private PrescriptionScanRepository prescriptionScanRepository;
  @Mock private CloudinaryStorageService cloudinaryStorageService;
  @Mock private PrescriptionScanExtractionService extractionService;
  @Mock private PrescriptionScanSseService prescriptionScanSseService;
  @Mock private TransactionTemplate transactionTemplate;
  @Mock private TransactionStatus transactionStatus;

  private PrescriptionScanProcessingService service;

  private final UUID scanId = UUID.randomUUID();
  private final AtomicReference<PrescriptionScan> scanRef = new AtomicReference<>();

  @BeforeEach
  void setUp() {
    service =
        new PrescriptionScanProcessingService(
            prescriptionScanRepository,
            cloudinaryStorageService,
            extractionService,
            prescriptionScanSseService,
            transactionTemplate);

    Elderly elderly = new Elderly();
    elderly.setId(UUID.randomUUID());
    User coordinator = new User();
    coordinator.setId(UUID.randomUUID());
    PrescriptionScan scan =
        PrescriptionScan.builder()
            .elderly(elderly)
            .coordinator(coordinator)
            .imageUrl("cloudinary:image:authenticated:prescription-scans/x:jpg")
            .urlType(PrescriptionScanUrlType.REMOTE)
            .processingStatus(PrescriptionScanProcessingStatus.UPLOADED)
            .scannedAt(LocalDateTime.now())
            .build();
    scan.setId(scanId);
    scanRef.set(scan);

    when(prescriptionScanRepository.findById(scanId)).thenAnswer(inv -> Optional.of(scanRef.get()));
    when(prescriptionScanRepository.save(any()))
        .thenAnswer(
            inv -> {
              PrescriptionScan s = inv.getArgument(0);
              scanRef.set(s);
              return s;
            });

    when(transactionTemplate.execute(any()))
        .thenAnswer(
            inv -> {
              TransactionCallback<?> cb = inv.getArgument(0);
              return cb.doInTransaction(transactionStatus);
            });
    org.mockito.Mockito.doAnswer(
            inv -> {
              Consumer<TransactionStatus> consumer = inv.getArgument(0);
              consumer.accept(transactionStatus);
              return null;
            })
        .when(transactionTemplate)
        .executeWithoutResult(any());

    when(cloudinaryStorageService.toDeliveryUrl(any())).thenReturn("https://signed.example/rx.jpg");
  }

  @Test
  void processAsync_emptyExtraction_marksUnreadable() {
    when(extractionService.extractDrafts(eq("https://signed.example/rx.jpg")))
        .thenReturn(java.util.List.of());
    when(extractionService.persistDrafts(any(), any())).thenReturn(0);

    service.processAsync(scanId);

    assertThat(scanRef.get().getProcessingStatus())
        .isEqualTo(PrescriptionScanProcessingStatus.COMPLETED);
    assertThat(scanRef.get().getFailureCode()).isEqualTo(PrescriptionScanFailureCode.UNREADABLE);
    verify(prescriptionScanSseService, atLeastOnce()).publishStatusUpdate(scanId);
  }

  @Test
  void processAsync_withItems_clearsFailure() {
    when(extractionService.extractDrafts(eq("https://signed.example/rx.jpg")))
        .thenReturn(java.util.List.of());
    when(extractionService.persistDrafts(any(), any())).thenReturn(2);

    service.processAsync(scanId);

    assertThat(scanRef.get().getProcessingStatus())
        .isEqualTo(PrescriptionScanProcessingStatus.COMPLETED);
    assertThat(scanRef.get().getFailureCode()).isNull();
  }

  @Test
  void processAsync_groqFailure_marksError() {
    when(extractionService.extractDrafts(eq("https://signed.example/rx.jpg")))
        .thenThrow(new IllegalStateException("Groq down"));

    service.processAsync(scanId);

    assertThat(scanRef.get().getProcessingStatus())
        .isEqualTo(PrescriptionScanProcessingStatus.ERROR);
    assertThat(scanRef.get().getFailureCode()).isEqualTo(PrescriptionScanFailureCode.GROQ_ERROR);
  }
}
