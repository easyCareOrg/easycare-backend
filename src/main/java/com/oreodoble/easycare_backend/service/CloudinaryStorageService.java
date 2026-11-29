package com.oreodoble.easycare_backend.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stores handover audio as Cloudinary <em>authenticated</em> assets (not publicly readable) and
 * issues signed delivery URLs when the backend needs to expose them to clients or Groq.
 *
 * <p>Database values use a stable reference {@code
 * cloudinary:{resourceType}:{type}:{publicId}:{format}} instead of a raw {@code
 * https://res.cloudinary.com/...} URL.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CloudinaryStorageService {

  static final String REF_PREFIX = "cloudinary:";

  private final Cloudinary cloudinary;

  /**
   * Uploads the file as an authenticated video/audio asset and returns a stable Cloudinary
   * reference to persist in the database (not a playable URL).
   */
  public String uploadHandoverAudio(MultipartFile file, UUID elderlyId, UUID handoverAudioId) {
    return uploadAuthenticated(
        file,
        "video",
        "handovers/" + elderlyId,
        handoverAudioId.toString(),
        deriveFormatFromFilename(file != null ? file.getOriginalFilename() : null, "m4a"),
        "El archivo de audio es obligatorio",
        "Error al subir el audio a Cloudinary");
  }

  /**
   * Uploads a family-chat image as an authenticated image asset and returns a stable Cloudinary
   * reference to persist in the database (not a delivery URL).
   */
  public String uploadFamilyChatImage(MultipartFile file, UUID elderlyId, UUID messageId) {
    return uploadAuthenticated(
        file,
        "image",
        "family-chat/" + elderlyId,
        messageId.toString(),
        deriveFormatFromFilename(file != null ? file.getOriginalFilename() : null, "jpg"),
        "El archivo de imagen es obligatorio",
        "Error al subir la imagen a Cloudinary");
  }

  /**
   * Uploads a prescription-scan image as an authenticated image asset and returns a stable
   * Cloudinary reference (not a delivery URL). Images are ephemeral and destroyed after review.
   */
  public String uploadPrescriptionScanImage(MultipartFile file, UUID elderlyId, UUID scanId) {
    return uploadAuthenticated(
        file,
        "image",
        "prescription-scans/" + elderlyId,
        scanId.toString(),
        deriveFormatFromFilename(file != null ? file.getOriginalFilename() : null, "jpg"),
        "El archivo de imagen es obligatorio",
        "Error al subir la imagen del escaneo a Cloudinary");
  }

  /**
   * Uploads a logbook attachment (image or PDF) as an authenticated Cloudinary asset and returns a
   * stable Cloudinary reference to persist in the database (not a delivery URL).
   */
  public String uploadLogbookAttachment(
      MultipartFile file, UUID elderlyId, UUID attachmentId, String mimeType) {
    boolean isPdf = "application/pdf".equalsIgnoreCase(mimeType);
    String resourceType = isPdf ? "raw" : "image";
    String publicId = isPdf ? attachmentId + ".pdf" : attachmentId.toString();
    String fallbackFormat =
        isPdf ? "pdf" : ("image/png".equalsIgnoreCase(mimeType) ? "png" : "jpg");
    return uploadAuthenticated(
        file,
        resourceType,
        "logbook-attachments/" + elderlyId,
        publicId,
        fallbackFormat,
        "El archivo adjunto es obligatorio",
        "Error al subir el archivo adjunto a Cloudinary");
  }

  /**
   * Best-effort delete of a Cloudinary asset. Returns {@code true} when Cloudinary accepted the
   * destroy call; swallows transport/API failures so chat soft-delete is never blocked.
   */
  public boolean destroyRef(String storedRef) {
    if (storedRef == null || storedRef.isBlank() || !isCloudinaryRef(storedRef.trim())) {
      return false;
    }
    try {
      CloudinaryRef ref = parseRef(storedRef.trim());
      @SuppressWarnings("unchecked")
      Map<String, Object> result =
          cloudinary
              .uploader()
              .destroy(
                  ref.publicId(),
                  ObjectUtils.asMap(
                      "resource_type", ref.resourceType(), "type", ref.type(), "invalidate", true));
      Object status = result == null ? null : result.get("result");
      return "ok".equals(status) || "not found".equals(status);
    } catch (Exception e) {
      return false;
    }
  }

  private String uploadAuthenticated(
      MultipartFile file,
      String defaultResourceType,
      String folder,
      String publicId,
      String fallbackFormat,
      String emptyMessage,
      String errorMessage) {
    if (file == null || file.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, emptyMessage);
    }

    try {
      @SuppressWarnings("unchecked")
      Map<String, Object> result =
          cloudinary
              .uploader()
              .upload(
                  file.getBytes(),
                  ObjectUtils.asMap(
                      "resource_type",
                      defaultResourceType,
                      "type",
                      "authenticated",
                      "folder",
                      folder,
                      "public_id",
                      publicId,
                      "overwrite",
                      true,
                      "invalidate",
                      true));

      String resolvedPublicId = asNonBlank(result.get("public_id"));
      if (resolvedPublicId == null) {
        throw new ResponseStatusException(
            HttpStatus.BAD_GATEWAY, "Cloudinary no devolvió public_id");
      }

      String resourceType = asNonBlank(result.get("resource_type"));
      if (resourceType == null) {
        resourceType = defaultResourceType;
      }
      String type = asNonBlank(result.get("type"));
      if (type == null) {
        type = "authenticated";
      }
      String format = asNonBlank(result.get("format"));
      if (format == null) {
        format = fallbackFormat;
      }

      return serializeRef(resourceType, type, resolvedPublicId, format);
    } catch (IOException e) {
      log.error("Cloudinary upload IO error ({}/{}): {}", folder, publicId, e.getMessage(), e);
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, errorMessage, e);
    } catch (ResponseStatusException e) {
      throw e;
    } catch (RuntimeException e) {
      log.error("Cloudinary upload error ({}/{}): {}", folder, publicId, e.getMessage(), e);
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, errorMessage, e);
    }
  }

  /**
   * Turns a stored audio URL / Cloudinary ref into a temporarily usable HTTPS delivery URL. Legacy
   * plain HTTPS values are returned unchanged. Local placeholders are rejected.
   */
  public String toDeliveryUrl(String storedAudioUrl) {
    if (storedAudioUrl == null || storedAudioUrl.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No hay audio almacenado");
    }

    String trimmed = storedAudioUrl.trim();
    if (trimmed.startsWith("file://")
        || trimmed.startsWith("content://")
        || trimmed.startsWith("pending://")) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "El audio aún no está disponible en almacenamiento remoto");
    }

    if (!isCloudinaryRef(trimmed)) {
      // Legacy public / seed URLs
      return trimmed;
    }

    CloudinaryRef ref = parseRef(trimmed);
    try {
      var urlBuilder =
          cloudinary
              .url()
              .secure(true)
              .resourceType(ref.resourceType())
              .type(ref.type())
              .signed(true);
      boolean rawAlreadyHasExtension =
          "raw".equals(ref.resourceType())
              && ref.publicId()
                  .toLowerCase(Locale.ROOT)
                  .endsWith("." + ref.format().toLowerCase(Locale.ROOT));
      if (!rawAlreadyHasExtension) {
        urlBuilder.format(ref.format());
      }
      return urlBuilder.generate(ref.publicId());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "Error al firmar la URL de Cloudinary", e);
    }
  }

  /** Best-effort: if signing fails, returns the original value (e.g. for sync pull). */
  public String toDeliveryUrlOrPassthrough(String storedAudioUrl) {
    if (storedAudioUrl == null || storedAudioUrl.isBlank()) {
      return storedAudioUrl;
    }
    try {
      return toDeliveryUrl(storedAudioUrl);
    } catch (RuntimeException e) {
      return storedAudioUrl;
    }
  }

  public static boolean isCloudinaryRef(String value) {
    return value != null && value.startsWith(REF_PREFIX);
  }

  static String serializeRef(String resourceType, String type, String publicId, String format) {
    return REF_PREFIX + resourceType + ":" + type + ":" + publicId + ":" + format;
  }

  public static CloudinaryRef parseRef(String stored) {
    // cloudinary:{resourceType}:{type}:{publicId}:{format}
    // publicId may contain '/' (folder path) but not ':'
    String body = stored.substring(REF_PREFIX.length());
    int first = body.indexOf(':');
    int second = first < 0 ? -1 : body.indexOf(':', first + 1);
    int last = body.lastIndexOf(':');
    if (first < 0 || second < 0 || last <= second) {
      throw new ResponseStatusException(
          HttpStatus.INTERNAL_SERVER_ERROR, "Referencia Cloudinary inválida");
    }
    String resourceType = body.substring(0, first);
    String type = body.substring(first + 1, second);
    String publicId = body.substring(second + 1, last);
    String format = body.substring(last + 1);
    if (resourceType.isBlank() || type.isBlank() || publicId.isBlank() || format.isBlank()) {
      throw new ResponseStatusException(
          HttpStatus.INTERNAL_SERVER_ERROR, "Referencia Cloudinary inválida");
    }
    return new CloudinaryRef(resourceType, type, publicId, format);
  }

  private static String deriveFormatFromFilename(String filename, String fallback) {
    if (filename == null || filename.isBlank()) {
      return fallback;
    }
    int dot = filename.lastIndexOf('.');
    if (dot < 0 || dot == filename.length() - 1) {
      return fallback;
    }
    return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
  }

  private static String asNonBlank(Object value) {
    if (value == null) {
      return null;
    }
    String text = value.toString().trim();
    return text.isEmpty() ? null : text;
  }

  public record CloudinaryRef(String resourceType, String type, String publicId, String format) {}
}
