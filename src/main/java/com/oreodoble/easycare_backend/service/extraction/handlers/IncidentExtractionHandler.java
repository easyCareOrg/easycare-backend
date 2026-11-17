package com.oreodoble.easycare_backend.service.extraction.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.model.enums.IncidentSeverity;
import com.oreodoble.easycare_backend.model.enums.IncidentType;
import com.oreodoble.easycare_backend.service.extraction.HandoverCareContext;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionDraft;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionTypeHandler;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class IncidentExtractionHandler implements HandoverExtractionTypeHandler {

  private final ObjectMapper objectMapper;

  @Override
  public HandoverExtractionType type() {
    return HandoverExtractionType.INCIDENT;
  }

  @Override
  public HandoverExtractionDraft parseItem(JsonNode item, HandoverCareContext context) {
    String description = text(item, "description");
    if (description == null || description.isBlank()) {
      return null;
    }
    IncidentType incidentType =
        parseEnum(IncidentType.class, text(item, "incidentType"), IncidentType.OTHER);
    IncidentSeverity severity =
        parseEnum(IncidentSeverity.class, text(item, "severity"), IncidentSeverity.MEDIUM);
    boolean requiresMedical =
        item.has("requiresMedicalAttention")
            && item.get("requiresMedicalAttention").asBoolean(false);

    ObjectNode payload = objectMapper.createObjectNode();
    payload.put("type", incidentType.name());
    payload.put("severity", severity.name());
    payload.put("description", description.trim());
    payload.put("requiresMedicalAttention", requiresMedical);
    String occurredAt = text(item, "occurredAt");
    if (occurredAt != null && !occurredAt.isBlank()) {
      payload.put("occurredAt", occurredAt.trim());
    }

    HandoverExtractionDraft draft = new HandoverExtractionDraft();
    draft.setType(HandoverExtractionType.INCIDENT);
    draft.setPayloadJson(payload.toString());
    draft.setSourceExcerpt(text(item, "sourceExcerpt"));
    if (item.hasNonNull("confidence")) {
      draft.setConfidence((float) item.get("confidence").asDouble());
    }
    return draft;
  }

  @Override
  public void applyDeterministicDedupe(HandoverExtractionDraft draft, HandoverCareContext context) {
    try {
      JsonNode payload = objectMapper.readTree(draft.getPayloadJson());
      IncidentType type = IncidentType.valueOf(payload.get("type").asText());
      String description = normalize(payload.get("description").asText());
      for (Incident existing : context.incidents()) {
        if (existing.getType() != type) {
          continue;
        }
        String existingDesc = normalize(existing.getDescription());
        if (existingDesc.equals(description)
            || existingDesc.contains(description)
            || description.contains(existingDesc)
            || tokenOverlap(existingDesc, description) >= 0.6) {
          draft.setStatus(HandoverExtractionStatus.DUPLICATE);
          draft.setDuplicateOfId(existing.getId());
          draft.setMatchedEntityId(existing.getId());
          return;
        }
      }
    } catch (Exception ignored) {
      // leave as PENDING_REVIEW
    }
  }

  private static double tokenOverlap(String a, String b) {
    String[] ta = a.split("\\s+");
    String[] tb = b.split("\\s+");
    if (ta.length == 0 || tb.length == 0) {
      return 0;
    }
    int hits = 0;
    for (String t : ta) {
      if (t.length() < 3) {
        continue;
      }
      for (String u : tb) {
        if (t.equals(u)) {
          hits++;
          break;
        }
      }
    }
    return (double) hits / Math.max(ta.length, tb.length);
  }

  private static String text(JsonNode node, String field) {
    return node.hasNonNull(field) ? node.get(field).asText() : null;
  }

  private static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, E fallback) {
    if (raw == null || raw.isBlank()) {
      return fallback;
    }
    try {
      return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      return fallback;
    }
  }

  private static String normalize(String value) {
    return value == null
        ? ""
        : value
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
            .replaceAll("\\s+", " ")
            .trim();
  }
}
