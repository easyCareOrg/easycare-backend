package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.dto.handover.HandoverAudioPlaybackUrlResponse;
import com.oreodoble.easycare_backend.dto.handover.HandoverAudioResponse;
import com.oreodoble.easycare_backend.mapper.HandoverAudioMapper;
import com.oreodoble.easycare_backend.model.HandoverAudio;
import com.oreodoble.easycare_backend.model.enums.AudioProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.AudioUrlType;
import com.oreodoble.easycare_backend.repository.HandoverAudioRepository;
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
public class HandoverAudioService {

  private final HandoverAudioRepository handoverAudioRepository;
  private final ElderlyAccessService elderlyAccessService;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final HandoverAudioProcessingService handoverAudioProcessingService;
  private final HandoverAudioSseService handoverAudioSseService;
  private final HandoverAudioMapper handoverAudioMapper;

  @Transactional
  public HandoverAudioResponse uploadAudio(UUID handoverAudioId, UUID userId, MultipartFile file) {
    return uploadAudio(handoverAudioId, userId, file, null);
  }

  @Transactional
  public HandoverAudioResponse uploadAudio(
      UUID handoverAudioId, UUID userId, MultipartFile file, String acceptLanguage) {
    HandoverAudio audio =
        handoverAudioRepository
            .findById(handoverAudioId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Handover audio no encontrado"));

    elderlyAccessService.findAccessibleBy(audio.getElderly().getId(), userId);

    String cloudinaryRef =
        cloudinaryStorageService.uploadHandoverAudio(
            file, audio.getElderly().getId(), audio.getId());

    audio.setAudioUrl(cloudinaryRef);
    audio.setUrlType(AudioUrlType.REMOTE);
    audio.setProcessingStatus(AudioProcessingStatus.UPLOADED);
    HandoverAudio saved = handoverAudioRepository.save(audio);

    SupportedLanguage language = SupportedLanguage.fromAcceptLanguage(acceptLanguage);
    enqueueProcessingAfterCommit(saved.getId(), language);
    return toClientResponse(saved);
  }

  @Transactional(readOnly = true)
  public HandoverAudioPlaybackUrlResponse getPlaybackUrl(UUID handoverAudioId, UUID userId) {
    HandoverAudio audio =
        handoverAudioRepository
            .findById(handoverAudioId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Handover audio no encontrado"));

    elderlyAccessService.findAccessibleBy(audio.getElderly().getId(), userId);

    return new HandoverAudioPlaybackUrlResponse(
        cloudinaryStorageService.toDeliveryUrl(audio.getAudioUrl()));
  }

  HandoverAudioResponse toClientResponse(HandoverAudio audio) {
    HandoverAudioResponse mapped = handoverAudioMapper.toResponse(audio);
    return new HandoverAudioResponse(
        mapped.id(),
        mapped.elderlyId(),
        mapped.caregiverId(),
        cloudinaryStorageService.toDeliveryUrl(audio.getAudioUrl()),
        mapped.urlType(),
        mapped.processingStatus(),
        mapped.transcriptionText(),
        mapped.summaryText(),
        mapped.extractedTags(),
        mapped.recordedAt(),
        mapped.createdAt(),
        mapped.updatedAt());
  }

  private void enqueueProcessingAfterCommit(UUID handoverAudioId, SupportedLanguage language) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      handoverAudioSseService.publishStatusUpdate(handoverAudioId);
      handoverAudioProcessingService.processAsync(handoverAudioId, language);
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            handoverAudioSseService.publishStatusUpdate(handoverAudioId);
            handoverAudioProcessingService.processAsync(handoverAudioId, language);
          }
        });
  }
}
