package com.oreodoble.easycare_backend.service.extraction.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.service.extraction.HandoverCareContext;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionDraft;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionTypeHandler;
import org.springframework.stereotype.Component;

/** Reserved type — not confirmed in MVP UI, but kept in the registry for easy extension. */
@Component
public class NoteExtractionHandler implements HandoverExtractionTypeHandler {

  @Override
  public HandoverExtractionType type() {
    return HandoverExtractionType.NOTE;
  }

  @Override
  public boolean supported() {
    return false;
  }

  @Override
  public HandoverExtractionDraft parseItem(JsonNode item, HandoverCareContext context) {
    return null;
  }

  @Override
  public void applyDeterministicDedupe(HandoverExtractionDraft draft, HandoverCareContext context) {
    // no-op
  }
}
