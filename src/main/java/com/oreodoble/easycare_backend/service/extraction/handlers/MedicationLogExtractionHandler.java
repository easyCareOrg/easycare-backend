package com.oreodoble.easycare_backend.service.extraction.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.service.extraction.HandoverCareContext;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionDraft;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionTypeHandler;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MedicationLogExtractionHandler implements HandoverExtractionTypeHandler {

  private static final long MATCH_WINDOW_MS = 30 * 60 * 1000L;

  private final ObjectMapper objectMapper;

  @Override
  public HandoverExtractionType type() {
    return HandoverExtractionType.MEDICATION_LOG;
  }

  @Override
  public HandoverExtractionDraft parseItem(JsonNode item, HandoverCareContext context) {
    UUID prescriptionId = parseUuid(text(item, "prescriptionId"));
    String medicationName = text(item, "medicationName");
    Prescription matched = null;
    if (prescriptionId != null) {
      matched =
          context.prescriptions().stream()
              .filter(p -> p.getId().equals(prescriptionId))
              .findFirst()
              .orElse(null);
    }
    if (matched == null && medicationName != null && !medicationName.isBlank()) {
      String normalized = normalize(medicationName);
      matched =
          context.prescriptions().stream()
              .filter(
                  p ->
                      p.getMedication() != null
                          && (normalize(p.getMedication().getName()).contains(normalized)
                              || normalized.contains(normalize(p.getMedication().getName()))))
              .findFirst()
              .orElse(null);
    }
    if (matched == null) {
      return null;
    }

    String outcome = text(item, "outcome");
    if (outcome == null || outcome.isBlank()) {
      outcome = "ADMINISTERED";
    }
    outcome = outcome.trim().toUpperCase(Locale.ROOT);
    if (!outcome.equals("ADMINISTERED")
        && !outcome.equals("OMITTED")
        && !outcome.equals("REFUSED")) {
      outcome = "ADMINISTERED";
    }

    long scheduledMs = resolveScheduledTimeMs(item, matched, context);

    ObjectNode payload = objectMapper.createObjectNode();
    payload.put("prescriptionId", matched.getId().toString());
    payload.put(
        "medicationName",
        matched.getMedication() != null ? matched.getMedication().getName() : medicationName);
    payload.put("scheduledTime", scheduledMs);
    payload.put("outcome", outcome);
    String reason = text(item, "reason");
    if (reason != null && !reason.isBlank()) {
      payload.put("reason", reason.trim());
    }

    HandoverExtractionDraft draft = new HandoverExtractionDraft();
    draft.setType(HandoverExtractionType.MEDICATION_LOG);
    draft.setMatchedEntityId(matched.getId());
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
      UUID prescriptionId = UUID.fromString(payload.get("prescriptionId").asText());
      long scheduledMs = payload.get("scheduledTime").asLong();
      LocalDateTime scheduled = LocalDateTime.ofEpochSecond(scheduledMs / 1000, 0, ZoneOffset.UTC);
      // scheduledTime is local epoch ms from client convention; compare by epoch millis window
      MedicationLog closest =
          context.medicationLogs().stream()
              .filter(l -> l.getPrescription().getId().equals(prescriptionId))
              .min(
                  Comparator.comparingLong(
                      l ->
                          Math.abs(
                              l.getScheduledTime().toInstant(ZoneOffset.UTC).toEpochMilli()
                                  - scheduledMs)))
              .orElse(null);
      if (closest != null) {
        long existingMs = closest.getScheduledTime().toInstant(ZoneOffset.UTC).toEpochMilli();
        if (Math.abs(existingMs - scheduledMs) <= MATCH_WINDOW_MS
            || closest.getScheduledTime().equals(scheduled)) {
          draft.setStatus(HandoverExtractionStatus.DUPLICATE);
          draft.setDuplicateOfId(closest.getId());
        }
      }
    } catch (Exception ignored) {
      // leave PENDING_REVIEW
    }
  }

  private long resolveScheduledTimeMs(
      JsonNode item, Prescription matched, HandoverCareContext context) {
    String raw = text(item, "scheduledTime");
    if (raw != null && !raw.isBlank()) {
      try {
        if (raw.chars().allMatch(Character::isDigit)) {
          return Long.parseLong(raw);
        }
        return LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC).toEpochMilli();
      } catch (DateTimeParseException | NumberFormatException ignored) {
        // fall through
      }
    }
    LocalDateTime candidate = LocalDateTime.of(context.day(), matched.getIntakeTime());
    return candidate.toInstant(ZoneOffset.UTC).toEpochMilli();
  }

  private static String text(JsonNode node, String field) {
    return node.hasNonNull(field) ? node.get(field).asText() : null;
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

  private static String normalize(String value) {
    return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
  }
}
