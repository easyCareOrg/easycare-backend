package com.oreodoble.easycare_backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oreodoble.easycare_backend.dto.attachment.LogbookAttachmentDownloadUrlResponse;
import com.oreodoble.easycare_backend.dto.attachment.LogbookAttachmentResponse;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.LogbookAttachment;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.AttachmentEntryType;
import com.oreodoble.easycare_backend.model.enums.AttachmentUploadStatus;
import com.oreodoble.easycare_backend.model.enums.AttachmentUrlType;
import com.oreodoble.easycare_backend.repository.LogbookAttachmentRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class LogbookAttachmentServiceTest {

  @Mock private LogbookAttachmentRepository repository;
  @Mock private ElderlyAccessService elderlyAccessService;
  @Mock private CloudinaryStorageService cloudinaryStorageService;
  @Mock private NamedParameterJdbcTemplate jdbc;

  private LogbookAttachmentService service;

  private final UUID attachmentId = UUID.randomUUID();
  private final UUID elderlyId = UUID.randomUUID();
  private final UUID caregiverId = UUID.randomUUID();
  private final UUID coordinatorId = UUID.randomUUID();
  private final UUID entryId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    service =
        new LogbookAttachmentService(
            repository, elderlyAccessService, cloudinaryStorageService, jdbc);
  }

  private LogbookAttachment attachment(
      String mimeType, String fileUrl, AttachmentUrlType urlType, AttachmentUploadStatus status) {
    Elderly elderly = new Elderly();
    elderly.setId(elderlyId);
    User caregiver = new User();
    caregiver.setId(caregiverId);
    LogbookAttachment entity =
        LogbookAttachment.builder()
            .elderly(elderly)
            .caregiver(caregiver)
            .entryType(AttachmentEntryType.INCIDENT)
            .entryId(entryId)
            .fileName("informe.pdf")
            .mimeType(mimeType)
            .fileSize(1024L)
            .fileUrl(fileUrl)
            .urlType(urlType)
            .uploadStatus(status)
            .build();
    entity.setId(attachmentId);
    entity.setCreatedAt(LocalDateTime.now());
    entity.setUpdatedAt(LocalDateTime.now());
    return entity;
  }

  @Test
  void uploadFile_acceptsValidJpegAndUpdatesToRemoteUploaded() {
    LogbookAttachment entity =
        attachment(
            "image/jpeg",
            "pending://local",
            AttachmentUrlType.LOCAL,
            AttachmentUploadStatus.PENDING);
    byte[] jpegBytes = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00};
    MockMultipartFile file = new MockMultipartFile("file", "foto.jpg", "image/jpeg", jpegBytes);

    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findCaregiverAccessibleBy(elderlyId, caregiverId))
        .thenReturn(entity.getElderly());
    when(cloudinaryStorageService.uploadLogbookAttachment(
            any(), eq(elderlyId), eq(attachmentId), eq("image/jpeg")))
        .thenReturn("cloudinary:image:authenticated:logbook-attachments/e/a:jpg");
    when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(cloudinaryStorageService.toDeliveryUrlOrPassthrough(any()))
        .thenReturn("https://res.cloudinary.com/demo/image/authenticated/s--sig--/a.jpg");

    LogbookAttachmentResponse response = service.uploadFile(attachmentId, caregiverId, file);

    assertThat(response.urlType()).isEqualTo(AttachmentUrlType.REMOTE);
    assertThat(response.uploadStatus()).isEqualTo(AttachmentUploadStatus.UPLOADED);
    assertThat(response.mimeType()).isEqualTo("image/jpeg");
    assertThat(response.fileSize()).isEqualTo(jpegBytes.length);
    assertThat(response.fileUrl()).startsWith("https://res.cloudinary.com/");
  }

  @Test
  void uploadFile_acceptsValidPdfMagicBytes() {
    LogbookAttachment entity =
        attachment(
            "application/pdf",
            "pending://local",
            AttachmentUrlType.LOCAL,
            AttachmentUploadStatus.PENDING);
    byte[] pdfBytes = "%PDF-1.7\n1 0 obj\n".getBytes(StandardCharsets.US_ASCII);
    MockMultipartFile file =
        new MockMultipartFile("file", "informe.pdf", "application/pdf", pdfBytes);

    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findCaregiverAccessibleBy(elderlyId, caregiverId))
        .thenReturn(entity.getElderly());
    when(cloudinaryStorageService.uploadLogbookAttachment(
            any(), eq(elderlyId), eq(attachmentId), eq("application/pdf")))
        .thenReturn("cloudinary:raw:authenticated:logbook-attachments/e/a.pdf:pdf");
    when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(cloudinaryStorageService.toDeliveryUrlOrPassthrough(any()))
        .thenReturn("https://res.cloudinary.com/demo/raw/authenticated/s--sig--/a.pdf");

    LogbookAttachmentResponse response = service.uploadFile(attachmentId, caregiverId, file);

    assertThat(response.uploadStatus()).isEqualTo(AttachmentUploadStatus.UPLOADED);
    assertThat(response.mimeType()).isEqualTo("application/pdf");
  }

  @Test
  void uploadFile_rejectsFileExceeding5Mb() {
    LogbookAttachment entity =
        attachment(
            "image/jpeg",
            "pending://local",
            AttachmentUrlType.LOCAL,
            AttachmentUploadStatus.PENDING);
    byte[] oversized = new byte[(int) (LogbookAttachmentService.MAX_FILE_SIZE_BYTES + 1)];
    oversized[0] = (byte) 0xFF;
    oversized[1] = (byte) 0xD8;
    oversized[2] = (byte) 0xFF;
    MockMultipartFile file = new MockMultipartFile("file", "huge.jpg", "image/jpeg", oversized);

    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findCaregiverAccessibleBy(elderlyId, caregiverId))
        .thenReturn(entity.getElderly());

    assertThatThrownBy(() -> service.uploadFile(attachmentId, caregiverId, file))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    verify(cloudinaryStorageService, never()).uploadLogbookAttachment(any(), any(), any(), any());
  }

  @Test
  void uploadFile_rejectsUnsupportedMagicBytes() {
    LogbookAttachment entity =
        attachment(
            "application/pdf",
            "pending://local",
            AttachmentUrlType.LOCAL,
            AttachmentUploadStatus.PENDING);
    MockMultipartFile file =
        new MockMultipartFile(
            "file",
            "fake.pdf",
            "application/pdf",
            "not a real pdf".getBytes(StandardCharsets.UTF_8));

    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findCaregiverAccessibleBy(elderlyId, caregiverId))
        .thenReturn(entity.getElderly());

    assertThatThrownBy(() -> service.uploadFile(attachmentId, caregiverId, file))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    verify(cloudinaryStorageService, never()).uploadLogbookAttachment(any(), any(), any(), any());
  }

  @Test
  void uploadFile_rejectsMimeMismatchBetweenDeclaredAndContent() {
    LogbookAttachment entity =
        attachment(
            "application/pdf",
            "pending://local",
            AttachmentUrlType.LOCAL,
            AttachmentUploadStatus.PENDING);
    byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
    MockMultipartFile file = new MockMultipartFile("file", "fake.pdf", "application/pdf", pngBytes);

    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findCaregiverAccessibleBy(elderlyId, caregiverId))
        .thenReturn(entity.getElderly());

    assertThatThrownBy(() -> service.uploadFile(attachmentId, caregiverId, file))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void uploadFile_rejectsCoordinatorWithoutCaregiverRole() {
    LogbookAttachment entity =
        attachment(
            "image/jpeg",
            "pending://local",
            AttachmentUrlType.LOCAL,
            AttachmentUploadStatus.PENDING);
    byte[] jpegBytes = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    MockMultipartFile file = new MockMultipartFile("file", "foto.jpg", "image/jpeg", jpegBytes);

    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findCaregiverAccessibleBy(elderlyId, coordinatorId))
        .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo cuidadores"));

    assertThatThrownBy(() -> service.uploadFile(attachmentId, coordinatorId, file))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void getDownloadUrl_allowsCoordinatorMemberAndReturnsSignedUrl() {
    LogbookAttachment entity =
        attachment(
            "application/pdf",
            "cloudinary:raw:authenticated:logbook-attachments/e/a.pdf:pdf",
            AttachmentUrlType.REMOTE,
            AttachmentUploadStatus.UPLOADED);
    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findAccessibleBy(elderlyId, coordinatorId))
        .thenReturn(entity.getElderly());
    when(cloudinaryStorageService.toDeliveryUrl(entity.getFileUrl()))
        .thenReturn("https://res.cloudinary.com/demo/raw/authenticated/s--sig--/a.pdf");

    LogbookAttachmentDownloadUrlResponse response =
        service.getDownloadUrl(attachmentId, coordinatorId);

    assertThat(response.downloadUrl())
        .isEqualTo("https://res.cloudinary.com/demo/raw/authenticated/s--sig--/a.pdf");
  }

  @Test
  void getDownloadUrl_returnsConflictWhileFileIsPendingLocal() {
    LogbookAttachment entity =
        attachment(
            "application/pdf",
            "pending://local",
            AttachmentUrlType.LOCAL,
            AttachmentUploadStatus.PENDING);
    when(repository.findById(attachmentId)).thenReturn(Optional.of(entity));
    when(elderlyAccessService.findAccessibleBy(elderlyId, coordinatorId))
        .thenReturn(entity.getElderly());

    assertThatThrownBy(() -> service.getDownloadUrl(attachmentId, coordinatorId))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.CONFLICT);
  }
}
