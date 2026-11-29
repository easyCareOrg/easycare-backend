package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.dto.attachment.LogbookAttachmentDownloadUrlResponse;
import com.oreodoble.easycare_backend.dto.attachment.LogbookAttachmentResponse;
import com.oreodoble.easycare_backend.model.LogbookAttachment;
import com.oreodoble.easycare_backend.model.enums.AttachmentEntryType;
import com.oreodoble.easycare_backend.model.enums.AttachmentUploadStatus;
import com.oreodoble.easycare_backend.model.enums.AttachmentUrlType;
import com.oreodoble.easycare_backend.repository.LogbookAttachmentRepository;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class LogbookAttachmentService {

  public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
  public static final Set<String> ALLOWED_MIME_TYPES =
      Set.of("image/jpeg", "image/png", "application/pdf");

  private final LogbookAttachmentRepository logbookAttachmentRepository;
  private final ElderlyAccessService elderlyAccessService;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final NamedParameterJdbcTemplate jdbc;

  @Transactional
  public LogbookAttachmentResponse uploadFile(UUID attachmentId, UUID userId, MultipartFile file) {
    LogbookAttachment attachment =
        logbookAttachmentRepository
            .findById(attachmentId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Archivo adjunto no encontrado"));

    elderlyAccessService.findCaregiverAccessibleBy(attachment.getElderly().getId(), userId);

    if (attachment.getCaregiver() == null
        || attachment.getCaregiver().getId() == null
        || !attachment.getCaregiver().getId().equals(userId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo adjunto no encontrado");
    }

    if (file == null || file.isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El archivo adjunto es obligatorio");
    }

    if (file.getSize() > MAX_FILE_SIZE_BYTES) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El archivo supera el tamaño máximo permitido de 5 MB");
    }

    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException ex) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "No se pudo leer el archivo adjunto", ex);
    }

    if (bytes.length == 0) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El archivo adjunto es obligatorio");
    }

    if (bytes.length > MAX_FILE_SIZE_BYTES) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El archivo supera el tamaño máximo permitido de 5 MB");
    }

    String detectedMime = detectMimeType(bytes);
    if (detectedMime == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Formato de archivo no admitido. Solo se permiten imágenes JPG, PNG y documentos PDF");
    }

    String declaredMime = normalizeMimeType(attachment.getMimeType());
    if (declaredMime != null && !declaredMime.equals(detectedMime)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El contenido del archivo no coincide con el formato declarado");
    }

    String cloudinaryRef =
        cloudinaryStorageService.uploadLogbookAttachment(
            file, attachment.getElderly().getId(), attachment.getId(), detectedMime);

    attachment.setFileUrl(cloudinaryRef);
    attachment.setMimeType(detectedMime);
    attachment.setFileSize((long) bytes.length);
    attachment.setUrlType(AttachmentUrlType.REMOTE);
    attachment.setUploadStatus(AttachmentUploadStatus.UPLOADED);
    LogbookAttachment saved = logbookAttachmentRepository.save(attachment);
    return toClientResponse(saved);
  }

  @Transactional(readOnly = true)
  public LogbookAttachmentDownloadUrlResponse getDownloadUrl(UUID attachmentId, UUID userId) {
    LogbookAttachment attachment =
        logbookAttachmentRepository
            .findById(attachmentId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Archivo adjunto no encontrado"));

    elderlyAccessService.findAccessibleBy(attachment.getElderly().getId(), userId);

    String storedUrl = attachment.getFileUrl();
    if (storedUrl == null || storedUrl.isBlank()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "No hay archivo almacenado para este adjunto");
    }
    String trimmed = storedUrl.trim();
    if (trimmed.startsWith("file://")
        || trimmed.startsWith("content://")
        || trimmed.startsWith("pending://")) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "El archivo adjunto aún no está disponible en el servidor");
    }

    return new LogbookAttachmentDownloadUrlResponse(
        cloudinaryStorageService.toDeliveryUrl(trimmed));
  }

  /** Best-effort Cloudinary cleanup scheduled after commit when soft-deleting an attachment. */
  public void destroyAssetBestEffort(UUID attachmentId) {
    if (attachmentId == null) {
      return;
    }
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            """
            SELECT file_url FROM logbook_attachments
            WHERE id = :id AND deleted_at IS NULL
            """,
            Map.of("id", attachmentId));
    scheduleDestroyAfterCommit(rows);
  }

  /**
   * Best-effort Cloudinary cleanup for all live attachments belonging to a soft-deleted logbook
   * parent entry (incident or vital sign).
   */
  public void destroyAssetsForParentBestEffort(AttachmentEntryType entryType, UUID entryId) {
    if (entryType == null || entryId == null) {
      return;
    }
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            """
            SELECT file_url FROM logbook_attachments
            WHERE entry_type = :entryType AND entry_id = :entryId AND deleted_at IS NULL
            """,
            Map.of("entryType", entryType.name(), "entryId", entryId));
    scheduleDestroyAfterCommit(rows);
  }

  private void scheduleDestroyAfterCommit(List<Map<String, Object>> rows) {
    List<String> refs =
        rows.stream()
            .map(row -> row.get("file_url"))
            .filter(
                value ->
                    value != null && CloudinaryStorageService.isCloudinaryRef(value.toString()))
            .map(Object::toString)
            .toList();
    if (refs.isEmpty()) {
      return;
    }
    Runnable destroy = () -> refs.forEach(cloudinaryStorageService::destroyRef);
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      destroy.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            destroy.run();
          }
        });
  }

  static String detectMimeType(byte[] bytes) {
    if (bytes == null) {
      return null;
    }
    // JPEG: FF D8 FF
    if (bytes.length >= 3
        && (bytes[0] & 0xFF) == 0xFF
        && (bytes[1] & 0xFF) == 0xD8
        && (bytes[2] & 0xFF) == 0xFF) {
      return "image/jpeg";
    }
    // PNG: 89 50 4E 47 0D 0A 1A 0A
    if (bytes.length >= 8
        && (bytes[0] & 0xFF) == 0x89
        && bytes[1] == 0x50
        && bytes[2] == 0x4E
        && bytes[3] == 0x47
        && bytes[4] == 0x0D
        && bytes[5] == 0x0A
        && bytes[6] == 0x1A
        && bytes[7] == 0x0A) {
      return "image/png";
    }
    // PDF: %PDF-
    if (bytes.length >= 5
        && bytes[0] == 0x25
        && bytes[1] == 0x50
        && bytes[2] == 0x44
        && bytes[3] == 0x46
        && bytes[4] == 0x2D) {
      return "application/pdf";
    }
    return null;
  }

  public static String normalizeMimeType(String mimeType) {
    if (mimeType == null || mimeType.isBlank()) {
      return null;
    }
    String normalized = mimeType.trim().toLowerCase(Locale.ROOT);
    if ("image/jpg".equals(normalized)) {
      return "image/jpeg";
    }
    return ALLOWED_MIME_TYPES.contains(normalized) ? normalized : null;
  }

  LogbookAttachmentResponse toClientResponse(LogbookAttachment attachment) {
    return new LogbookAttachmentResponse(
        attachment.getId(),
        attachment.getElderly() != null ? attachment.getElderly().getId() : null,
        attachment.getCaregiver() != null ? attachment.getCaregiver().getId() : null,
        attachment.getEntryType(),
        attachment.getEntryId(),
        attachment.getFileName(),
        attachment.getMimeType(),
        attachment.getFileSize(),
        cloudinaryStorageService.toDeliveryUrlOrPassthrough(attachment.getFileUrl()),
        attachment.getUrlType(),
        attachment.getUploadStatus(),
        attachment.getCreatedAt(),
        attachment.getUpdatedAt());
  }
}
