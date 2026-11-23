package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.dto.familychat.FamilyMessageMediaResponse;
import com.oreodoble.easycare_backend.dto.familychat.FamilyMessageMediaUrlResponse;
import com.oreodoble.easycare_backend.model.FamilyMessage;
import com.oreodoble.easycare_backend.repository.FamilyMessageRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class FamilyMessageMediaService {

  public static final String MEDIA_URL_TYPE_LOCAL = "LOCAL";
  public static final String MEDIA_URL_TYPE_REMOTE = "REMOTE";
  public static final String CONTENT_TYPE_IMAGE = "image";

  private final FamilyMessageRepository familyMessageRepository;
  private final ElderlyAccessService elderlyAccessService;
  private final CloudinaryStorageService cloudinaryStorageService;

  @Transactional
  public FamilyMessageMediaResponse uploadImage(UUID messageId, UUID userId, MultipartFile file) {
    FamilyMessage message =
        familyMessageRepository
            .findById(messageId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Mensaje no encontrado"));

    elderlyAccessService.findAccessibleBy(message.getElderly().getId(), userId);

    if (message.getSender() == null
        || message.getSender().getId() == null
        || !message.getSender().getId().equals(userId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Mensaje no encontrado");
    }

    if (!CONTENT_TYPE_IMAGE.equalsIgnoreCase(message.getContentType())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Solo se pueden subir imágenes a mensajes de tipo image");
    }

    String cloudinaryRef =
        cloudinaryStorageService.uploadFamilyChatImage(
            file, message.getElderly().getId(), message.getId());

    message.setMediaUrl(cloudinaryRef);
    message.setMediaUrlType(MEDIA_URL_TYPE_REMOTE);
    FamilyMessage saved = familyMessageRepository.save(message);
    return toClientResponse(saved);
  }

  @Transactional(readOnly = true)
  public FamilyMessageMediaUrlResponse getMediaUrl(UUID messageId, UUID userId) {
    FamilyMessage message =
        familyMessageRepository
            .findById(messageId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Mensaje no encontrado"));

    elderlyAccessService.findAccessibleBy(message.getElderly().getId(), userId);

    if (message.getMediaUrl() == null || message.getMediaUrl().isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No hay imagen almacenada");
    }

    return new FamilyMessageMediaUrlResponse(
        cloudinaryStorageService.toDeliveryUrl(message.getMediaUrl()));
  }

  FamilyMessageMediaResponse toClientResponse(FamilyMessage message) {
    return new FamilyMessageMediaResponse(
        message.getId(),
        message.getElderly() != null ? message.getElderly().getId() : null,
        message.getSender() != null ? message.getSender().getId() : null,
        message.getBody(),
        message.getContentType(),
        cloudinaryStorageService.toDeliveryUrl(message.getMediaUrl()),
        message.getMediaUrlType(),
        message.getCreatedAt(),
        message.getUpdatedAt());
  }
}
