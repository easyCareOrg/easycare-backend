package com.oreodoble.easycare_backend.service.extraction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.VitalSign;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.service.GroqChatClient;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class HandoverExtractionDeduper {

  private static final String SYSTEM_PROMPT =
      """
      Comparas borradores de INCIDENT y VITAL_SIGN con registros ya existentes.
      Los textos pueden estar en español, catalán o inglés (incluso mezclados): compara por significado.
      Responde SOLO JSON: {"duplicates":[{"index":0,"duplicateOfId":"uuid"}]}
      Marca duplicado solo si es claramente el mismo hecho ya registrado.
      No marques un borrador solo porque el tipo coincida; debe ser el mismo evento.
      Si no hay duplicados, duplicates = [].
      """;

  private final HandoverExtractionRegistry registry;
  private final GroqChatClient groqChatClient;
  private final ObjectMapper objectMapper;

  public void applyDeterministic(
      List<HandoverExtractionDraft> drafts, HandoverCareContext context) {
    for (HandoverExtractionDraft draft : drafts) {
      registry
          .find(draft.getType())
          .ifPresent(handler -> handler.applyDeterministicDedupe(draft, context));
    }
  }

  public void applyLlmPass(List<HandoverExtractionDraft> drafts, HandoverCareContext context) {
    // TASK / MEDICATION_LOG use deterministic dedupe only:
    // matching a PENDING catalog item means "propose completion/log", not duplicate.
    List<IndexedDraft> pending = new ArrayList<>();
    for (int i = 0; i < drafts.size(); i++) {
      HandoverExtractionDraft draft = drafts.get(i);
      if (draft.getStatus() == HandoverExtractionStatus.PENDING_REVIEW
          && (draft.getType() == HandoverExtractionType.INCIDENT
              || draft.getType() == HandoverExtractionType.VITAL_SIGN)) {
        pending.add(new IndexedDraft(i, draft));
      }
    }
    if (pending.isEmpty()) {
      return;
    }
    if (context.incidents().isEmpty() && context.vitalSigns().isEmpty()) {
      return;
    }

    try {
      String userPrompt = buildPrompt(pending, context);
      String raw = groqChatClient.chatJson(SYSTEM_PROMPT, userPrompt);
      JsonNode root = objectMapper.readTree(extractJsonObject(raw));
      JsonNode duplicates = root.get("duplicates");
      if (duplicates == null || !duplicates.isArray()) {
        return;
      }
      for (JsonNode dup : duplicates) {
        if (!dup.hasNonNull("index") || !dup.hasNonNull("duplicateOfId")) {
          continue;
        }
        int index = dup.get("index").asInt(-1);
        UUID duplicateOfId = parseUuid(dup.get("duplicateOfId").asText());
        if (index < 0 || index >= drafts.size() || duplicateOfId == null) {
          continue;
        }
        HandoverExtractionDraft draft = drafts.get(index);
        if (draft.getStatus() != HandoverExtractionStatus.PENDING_REVIEW) {
          continue;
        }
        if (draft.getType() != HandoverExtractionType.INCIDENT
            && draft.getType() != HandoverExtractionType.VITAL_SIGN) {
          continue;
        }
        draft.setStatus(HandoverExtractionStatus.DUPLICATE);
        draft.setDuplicateOfId(duplicateOfId);
        if (draft.getMatchedEntityId() == null) {
          draft.setMatchedEntityId(duplicateOfId);
        }
      }
    } catch (Exception e) {
      log.warn("LLM dedupe pass failed; keeping deterministic results only", e);
    }
  }

  private String buildPrompt(List<IndexedDraft> pending, HandoverCareContext context)
      throws Exception {
    ObjectNode root = objectMapper.createObjectNode();
    ArrayNode candidates = root.putArray("candidates");
    for (IndexedDraft indexed : pending) {
      ObjectNode node = candidates.addObject();
      node.put("index", indexed.index());
      node.put("type", indexed.draft().getType().name());
      node.put("payload", indexed.draft().getPayloadJson());
      if (indexed.draft().getSourceExcerpt() != null) {
        node.put("sourceExcerpt", indexed.draft().getSourceExcerpt());
      }
    }

    ArrayNode existing = root.putArray("existing");
    for (Incident incident : context.incidents()) {
      ObjectNode node = existing.addObject();
      node.put("id", incident.getId().toString());
      node.put("kind", "INCIDENT");
      node.put("type", incident.getType().name());
      node.put("description", incident.getDescription());
      node.put("occurredAt", incident.getOccurredAt().toString());
    }
    for (VitalSign vital : context.vitalSigns()) {
      if (vital.getType() == com.oreodoble.easycare_backend.model.enums.VitalSignType.CUSTOM) {
        continue;
      }
      ObjectNode node = existing.addObject();
      node.put("id", vital.getId().toString());
      node.put("kind", "VITAL_SIGN");
      node.put("type", vital.getType().name());
      node.put("valuePrimary", vital.getValuePrimary());
      if (vital.getValueSecondary() != null) {
        node.put("valueSecondary", vital.getValueSecondary());
      }
      node.put("measuredAt", vital.getMeasuredAt().toString());
    }

    return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
  }

  private static UUID parseUuid(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return UUID.fromString(raw.trim());
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  private static String extractJsonObject(String raw) {
    String trimmed = raw.trim();
    int start = trimmed.indexOf('{');
    int end = trimmed.lastIndexOf('}');
    if (start >= 0 && end > start) {
      return trimmed.substring(start, end + 1);
    }
    return trimmed;
  }

  private record IndexedDraft(int index, HandoverExtractionDraft draft) {}
}
