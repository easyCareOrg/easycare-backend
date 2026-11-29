package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.HandoverAudio;
import com.oreodoble.easycare_backend.model.enums.AudioProcessingStatus;
import com.oreodoble.easycare_backend.repository.HandoverAudioRepository;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class HandoverAudioProcessingService {

  private final HandoverAudioRepository handoverAudioRepository;
  private final GroqTranscriptionClient groqTranscriptionClient;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final HandoverAudioSseService handoverAudioSseService;
  private final HandoverExtractionService handoverExtractionService;
  private final TransactionTemplate transactionTemplate;

  @Async
  public void processAsync(UUID handoverAudioId) {
    processAsync(handoverAudioId, null);
  }

  @Async
  public void processAsync(UUID handoverAudioId, SupportedLanguage language) {
    try {
      String storedAudioUrl =
          transactionTemplate.execute(
              status -> {
                HandoverAudio audio =
                    handoverAudioRepository.findById(handoverAudioId).orElse(null);
                if (audio == null
                    || audio.getProcessingStatus() != AudioProcessingStatus.UPLOADED) {
                  return null;
                }
                audio.setProcessingStatus(AudioProcessingStatus.PROCESSING);
                handoverAudioRepository.save(audio);
                return audio.getAudioUrl();
              });

      if (storedAudioUrl == null) {
        return;
      }

      handoverAudioSseService.publishStatusUpdate(handoverAudioId);

      String deliveryUrl = cloudinaryStorageService.toDeliveryUrl(storedAudioUrl);
      String transcription =
          groqTranscriptionClient.transcribeFromUrl(
              deliveryUrl, deriveFilename(storedAudioUrl, deliveryUrl));

      transactionTemplate.executeWithoutResult(
          status -> {
            HandoverAudio audio =
                handoverAudioRepository
                    .findById(handoverAudioId)
                    .orElseThrow(
                        () ->
                            new IllegalStateException(
                                "Handover audio no encontrado: " + handoverAudioId));
            audio.setTranscriptionText(transcription);
            audio.setProcessingStatus(AudioProcessingStatus.EXTRACTING);
            handoverAudioRepository.save(audio);
          });

      handoverAudioSseService.publishStatusUpdate(handoverAudioId);

      runExtractionWithRetry(handoverAudioId, language);

      transactionTemplate.executeWithoutResult(
          status -> {
            HandoverAudio audio =
                handoverAudioRepository
                    .findById(handoverAudioId)
                    .orElseThrow(
                        () ->
                            new IllegalStateException(
                                "Handover audio no encontrado: " + handoverAudioId));
            if (audio.getProcessingStatus() == AudioProcessingStatus.EXTRACTING) {
              audio.setProcessingStatus(AudioProcessingStatus.COMPLETED);
              handoverAudioRepository.save(audio);
            }
          });

      handoverAudioSseService.publishStatusUpdate(handoverAudioId);
    } catch (Exception e) {
      log.error("Error procesando handover audio {}", handoverAudioId, e);
      transactionTemplate.executeWithoutResult(
          status ->
              handoverAudioRepository
                  .findById(handoverAudioId)
                  .ifPresent(
                      audio -> {
                        audio.setProcessingStatus(AudioProcessingStatus.ERROR);
                        handoverAudioRepository.save(audio);
                      }));
      handoverAudioSseService.publishStatusUpdate(handoverAudioId);
    }
  }

  private void runExtractionWithRetry(UUID handoverAudioId, SupportedLanguage language) {
    int attempts = 0;
    Exception last = null;
    while (attempts < 2) {
      attempts++;
      try {
        transactionTemplate.executeWithoutResult(
            status -> {
              HandoverAudio audio =
                  handoverAudioRepository
                      .findById(handoverAudioId)
                      .orElseThrow(
                          () ->
                              new IllegalStateException(
                                  "Handover audio no encontrado: " + handoverAudioId));
              handoverExtractionService.extractAndPersist(audio, language);
              handoverAudioRepository.save(audio);
            });
        return;
      } catch (Exception e) {
        last = e;
        log.warn("Extraction attempt {} failed for handover {}", attempts, handoverAudioId, e);
      }
    }
    throw new IllegalStateException(
        "Falló la extracción de handover tras reintentos: " + handoverAudioId, last);
  }

  private static String deriveFilename(String storedAudioUrl, String deliveryUrl) {
    if (CloudinaryStorageService.isCloudinaryRef(storedAudioUrl)) {
      try {
        CloudinaryStorageService.CloudinaryRef ref =
            CloudinaryStorageService.parseRef(storedAudioUrl);
        int slash = ref.publicId().lastIndexOf('/');
        String base = slash >= 0 ? ref.publicId().substring(slash + 1) : ref.publicId();
        return base + "." + ref.format();
      } catch (RuntimeException ignored) {
        // fall through
      }
    }
    return deriveFilenameFromUrl(deliveryUrl);
  }

  private static String deriveFilenameFromUrl(String audioUrl) {
    if (audioUrl == null || audioUrl.isBlank()) {
      return "handover-audio.m4a";
    }
    int slash = audioUrl.lastIndexOf('/');
    String last = slash >= 0 ? audioUrl.substring(slash + 1) : audioUrl;
    int query = last.indexOf('?');
    if (query >= 0) {
      last = last.substring(0, query);
    }
    return last.isBlank() ? "handover-audio.m4a" : last;
  }
}
