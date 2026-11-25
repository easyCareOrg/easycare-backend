package com.oreodoble.easycare_backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oreodoble.easycare_backend.dto.prescriptionscan.PrescriptionScanResponse;
import com.oreodoble.easycare_backend.mapper.PrescriptionScanMapper;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.PrescriptionScan;
import com.oreodoble.easycare_backend.model.PrescriptionScanItem;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanItemStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanUrlType;
import com.oreodoble.easycare_backend.repository.PrescriptionScanItemRepository;
import com.oreodoble.easycare_backend.repository.PrescriptionScanRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class PrescriptionScanServiceTest {

  @Mock private PrescriptionScanRepository prescriptionScanRepository;
  @Mock private PrescriptionScanItemRepository prescriptionScanItemRepository;
  @Mock private ElderlyAccessService elderlyAccessService;
  @Mock private CloudinaryStorageService cloudinaryStorageService;
  @Mock private PrescriptionScanProcessingService prescriptionScanProcessingService;
  @Mock private PrescriptionScanSseService prescriptionScanSseService;
  @Mock private PrescriptionScanMapper prescriptionScanMapper;

  private PrescriptionScanService service;

  private final UUID scanId = UUID.randomUUID();
  private final UUID elderlyId = UUID.randomUUID();
  private final UUID userId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    service =
        new PrescriptionScanService(
            prescriptionScanRepository,
            prescriptionScanItemRepository,
            elderlyAccessService,
            cloudinaryStorageService,
            prescriptionScanProcessingService,
            prescriptionScanSseService,
            prescriptionScanMapper);
  }

  private PrescriptionScan scan(
      PrescriptionScanProcessingStatus status, PrescriptionScanUrlType urlType, String imageUrl) {
    Elderly elderly = new Elderly();
    elderly.setId(elderlyId);
    User coordinator = new User();
    coordinator.setId(userId);
    PrescriptionScan entity =
        PrescriptionScan.builder()
            .elderly(elderly)
            .coordinator(coordinator)
            .imageUrl(imageUrl)
            .urlType(urlType)
            .processingStatus(status)
            .scannedAt(LocalDateTime.now())
            .build();
    entity.setId(scanId);
    entity.setCreatedAt(LocalDateTime.now());
    entity.setUpdatedAt(LocalDateTime.now());
    return entity;
  }

  private void stubMapper() {
    when(prescriptionScanMapper.toResponse(any()))
        .thenAnswer(
            inv -> {
              PrescriptionScan s = inv.getArgument(0);
              return new PrescriptionScanResponse(
                  s.getId(),
                  elderlyId,
                  userId,
                  s.getImageUrl(),
                  s.getUrlType(),
                  s.getProcessingStatus(),
                  s.getFailureCode(),
                  s.getFailureMessage(),
                  s.getScannedAt(),
                  s.getCreatedAt(),
                  s.getUpdatedAt());
            });
    when(cloudinaryStorageService.toDeliveryUrlOrPassthrough(any()))
        .thenAnswer(inv -> inv.getArgument(0));
  }

  @Test
  void uploadImage_setsUploadedAndEnqueuesProcessing() {
    PrescriptionScan entity =
        scan(
            PrescriptionScanProcessingStatus.PENDING,
            PrescriptionScanUrlType.LOCAL,
            "pending://local");
    when(prescriptionScanRepository.findById(scanId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findOwnedBy(elderlyId, userId)).thenReturn(entity.getElderly());
    when(cloudinaryStorageService.uploadPrescriptionScanImage(any(), eq(elderlyId), eq(scanId)))
        .thenReturn("cloudinary:image:authenticated:prescription-scans/x/y:jpg");
    when(prescriptionScanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    stubMapper();

    MockMultipartFile file =
        new MockMultipartFile("file", "rx.jpg", "image/jpeg", new byte[] {1, 2, 3});

    PrescriptionScanResponse response = service.uploadImage(scanId, userId, file);

    assertThat(response.processingStatus()).isEqualTo(PrescriptionScanProcessingStatus.UPLOADED);
    verify(prescriptionScanProcessingService).processAsync(scanId);
    verify(prescriptionScanSseService).publishStatusUpdate(scanId);
  }

  @Test
  void retry_requiresErrorStatus() {
    PrescriptionScan entity =
        scan(
            PrescriptionScanProcessingStatus.COMPLETED,
            PrescriptionScanUrlType.REMOTE,
            "cloudinary:image:authenticated:x:jpg");
    when(prescriptionScanRepository.findById(scanId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findOwnedBy(elderlyId, userId)).thenReturn(entity.getElderly());

    assertThatThrownBy(() -> service.retry(scanId, userId))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    verify(prescriptionScanProcessingService, never()).processAsync(any());
  }

  @Test
  void discard_destroysImageAndSoftDeletesItems() {
    PrescriptionScan entity =
        scan(
            PrescriptionScanProcessingStatus.COMPLETED,
            PrescriptionScanUrlType.REMOTE,
            "cloudinary:image:authenticated:x:jpg");
    when(prescriptionScanRepository.findById(scanId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findOwnedBy(elderlyId, userId)).thenReturn(entity.getElderly());
    when(prescriptionScanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service.discard(scanId, userId);

    verify(cloudinaryStorageService).destroyRef("cloudinary:image:authenticated:x:jpg");
    verify(prescriptionScanItemRepository).softDeleteByPrescriptionScanId(scanId);
    ArgumentCaptor<PrescriptionScan> captor = ArgumentCaptor.forClass(PrescriptionScan.class);
    verify(prescriptionScanRepository).save(captor.capture());
    assertThat(captor.getValue().getDeletedAt()).isNotNull();
  }

  @Test
  void destroyImageIfReviewComplete_onlyWhenAllResolved() {
    PrescriptionScan entity =
        scan(
            PrescriptionScanProcessingStatus.COMPLETED,
            PrescriptionScanUrlType.REMOTE,
            "cloudinary:image:authenticated:x:jpg");
    when(prescriptionScanRepository.findById(scanId)).thenReturn(Optional.of(entity));
    when(prescriptionScanItemRepository.findAllByPrescriptionScanIdAndDeletedAtIsNull(scanId))
        .thenReturn(
            List.of(
                PrescriptionScanItem.builder()
                    .status(PrescriptionScanItemStatus.CONFIRMED)
                    .payloadJson("{}")
                    .build(),
                PrescriptionScanItem.builder()
                    .status(PrescriptionScanItemStatus.DISMISSED)
                    .payloadJson("{}")
                    .build()));
    when(prescriptionScanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service.destroyImageIfReviewComplete(scanId);

    verify(cloudinaryStorageService).destroyRef("cloudinary:image:authenticated:x:jpg");
  }
}
