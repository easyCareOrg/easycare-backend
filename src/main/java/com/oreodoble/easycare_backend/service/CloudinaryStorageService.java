package com.oreodoble.easycare_backend.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
    if (file == null || file.isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "El archivo de audio es obligatorio");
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
                      "video",
                      "type",
                      "authenticated",
                      "folder",
                      "handovers/" + elderlyId,
                      "public_id",
                      handoverAudioId.toString(),
                      "overwrite",
                      true,
                      "invalidate",
                      true));

      String publicId = asNonBlank(result.get("public_id"));
      if (publicId == null) {
        throw new ResponseStatusException(
            HttpStatus.BAD_GATEWAY, "Cloudinary no devolvió public_id");
      }

      String resourceType = asNonBlank(result.get("resource_type"));
      if (resourceType == null) {
        resourceType = "video";
      }
      String type = asNonBlank(result.get("type"));
      if (type == null) {
        type = "authenticated";
      }
      String format = asNonBlank(result.get("format"));
      if (format == null) {
        format = deriveFormatFromFilename(file.getOriginalFilename());
      }

      return serializeRef(resourceType, type, publicId, format);
    } catch (IOException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "Error al subir el audio a Cloudinary", e);
    } catch (ResponseStatusException e) {
      throw e;
    } catch (RuntimeException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "Error al subir el audio a Cloudinary", e);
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
      return cloudinary
          .url()
          .secure(true)
          .resourceType(ref.resourceType())
          .type(ref.type())
          .format(ref.format())
          .signed(true)
          .generate(ref.publicId());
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

  private static String deriveFormatFromFilename(String filename) {
    if (filename == null || filename.isBlank()) {
      return "m4a";
    }
    int dot = filename.lastIndexOf('.');
    if (dot < 0 || dot == filename.length() - 1) {
      return "m4a";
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
