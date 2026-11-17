package com.oreodoble.easycare_backend.service.extraction;

import com.fasterxml.jackson.databind.JsonNode;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;

/** Per-type hooks for extraction validation and deterministic dedupe. */
public interface HandoverExtractionTypeHandler {

  HandoverExtractionType type();

  /** Whether this type is fully supported in the MVP pipeline. */
  default boolean supported() {
    return true;
  }

  /**
   * Normalize / validate an LLM item into a draft, or return null to discard. May set
   * matchedEntityId from catalog IDs.
   */
  HandoverExtractionDraft parseItem(JsonNode item, HandoverCareContext context);

  /** Apply deterministic duplicate detection; may mutate draft status. */
  void applyDeterministicDedupe(HandoverExtractionDraft draft, HandoverCareContext context);
}
