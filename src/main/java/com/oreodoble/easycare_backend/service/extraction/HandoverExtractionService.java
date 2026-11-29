package com.oreodoble.easycare_backend.service.extraction;

import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.HandoverAudio;
import com.oreodoble.easycare_backend.model.HandoverExtraction;
import com.oreodoble.easycare_backend.repository.HandoverExtractionRepository;
import com.oreodoble.easycare_backend.service.SupportedLanguage;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class HandoverExtractionService {

  private final HandoverCareContextLoader contextLoader;
  private final HandoverExtractionLlmService llmService;
  private final HandoverExtractionDeduper deduper;
  private final HandoverExtractionRepository extractionRepository;

  @Transactional
  public HandoverExtractionResult extractAndPersist(HandoverAudio audio) {
    return extractAndPersist(audio, null);
  }

  /**
   * Runs LLM extraction + two-pass dedupe and persists draft rows. Caller must already be in
   * EXTRACTING and have a transcription.
   */
  @Transactional
  public HandoverExtractionResult extractAndPersist(
      HandoverAudio audio, SupportedLanguage language) {
    UUID elderlyId = audio.getElderly().getId();
    HandoverCareContext context = contextLoader.load(elderlyId, audio.getRecordedAt());

    HandoverExtractionResult result =
        llmService.extract(audio.getTranscriptionText(), context, language);

    deduper.applyDeterministic(result.getItems(), context);
    deduper.applyLlmPass(result.getItems(), context);

    extractionRepository.softDeleteByHandoverAudioId(audio.getId());

    Elderly elderlyRef = audio.getElderly();
    for (HandoverExtractionDraft draft : result.getItems()) {
      HandoverExtraction entity =
          HandoverExtraction.builder()
              .handoverAudio(audio)
              .elderly(elderlyRef)
              .type(draft.getType())
              .status(draft.getStatus())
              .payloadJson(draft.getPayloadJson())
              .matchedEntityId(draft.getMatchedEntityId())
              .duplicateOfId(draft.getDuplicateOfId())
              .sourceExcerpt(draft.getSourceExcerpt())
              .confidence(draft.getConfidence())
              .build();
      extractionRepository.save(entity);
    }

    audio.setSummaryText(result.getSummary());
    log.info(
        "Handover {} extracted {} draft(s), summary length={}",
        audio.getId(),
        result.getItems().size(),
        result.getSummary() != null ? result.getSummary().length() : 0);
    return result;
  }

  @Transactional(readOnly = true)
  public List<HandoverExtraction> listForHandover(UUID handoverAudioId) {
    return extractionRepository.findAllByHandoverAudioIdAndDeletedAtIsNull(handoverAudioId);
  }
}
