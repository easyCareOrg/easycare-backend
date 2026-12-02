package com.oreodoble.easycare_backend.service.extraction.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oreodoble.easycare_backend.model.VitalSign;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.model.enums.VitalSignType;
import com.oreodoble.easycare_backend.service.extraction.HandoverCareContext;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionDraft;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionTypeHandler;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VitalSignExtractionHandler implements HandoverExtractionTypeHandler {

  private final ObjectMapper objectMapper;

  @Override
  public HandoverExtractionType type() {
    return HandoverExtractionType.VITAL_SIGN;
  }

  @Override
  public HandoverExtractionDraft parseItem(JsonNode item, HandoverCareContext context) {
    VitalSignType vitalType = parseEnum(VitalSignType.class, text(item, "vitalType"), null);
    if (vitalType == null) {
      vitalType = parseEnum(VitalSignType.class, text(item, "type"), null);
    }
    if (vitalType == null
        || vitalType == VitalSignType.CUSTOM
        || !item.hasNonNull("valuePrimary")) {
      return null;
    }
    float primary = (float) item.get("valuePrimary").asDouble();
    Float secondary =
        item.hasNonNull("valueSecondary") ? (float) item.get("valueSecondary").asDouble() : null;
    String unit = text(item, "unit");
    if (unit == null || unit.isBlank()) {
      unit = defaultUnit(vitalType);
    }

    ObjectNode payload = objectMapper.createObjectNode();
    payload.put("vitalType", vitalType.name());
    payload.put("valuePrimary", primary);
    if (secondary != null) {
      payload.put("valueSecondary", secondary);
    }
    payload.put("unit", unit);
    String measuredAt = text(item, "measuredAt");
    if (measuredAt != null && !measuredAt.isBlank()) {
      payload.put("measuredAt", measuredAt.trim());
    }

    HandoverExtractionDraft draft = new HandoverExtractionDraft();
    draft.setType(HandoverExtractionType.VITAL_SIGN);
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
      VitalSignType type = VitalSignType.valueOf(payload.get("vitalType").asText());
      float primary = (float) payload.get("valuePrimary").asDouble();
      Float secondary =
          payload.hasNonNull("valueSecondary")
              ? (float) payload.get("valueSecondary").asDouble()
              : null;
      for (VitalSign existing : context.vitalSigns()) {
        if (existing.getType() != type) {
          continue;
        }
        if (!approx(existing.getValuePrimary(), primary)) {
          continue;
        }
        if (secondary != null
            && existing.getValueSecondary() != null
            && !approx(existing.getValueSecondary(), secondary)) {
          continue;
        }
        draft.setStatus(HandoverExtractionStatus.DUPLICATE);
        draft.setDuplicateOfId(existing.getId());
        draft.setMatchedEntityId(existing.getId());
        return;
      }
    } catch (Exception ignored) {
      // leave PENDING_REVIEW
    }
  }

  private static boolean approx(float a, float b) {
    return Math.abs(a - b) < 0.15f;
  }

  private static String defaultUnit(VitalSignType type) {
    return switch (type) {
      case BLOOD_PRESSURE -> "mmHg";
      case HEART_RATE -> "lpm";
      case TEMPERATURE -> "ºC";
      case GLUCOSE -> "mg/dL";
      case OXYGEN_SATURATION -> "%";
      case WEIGHT -> "kg";
      case CUSTOM -> "";
    };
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
}
