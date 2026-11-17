package com.oreodoble.easycare_backend.service.extraction.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.model.enums.TaskStatus;
import com.oreodoble.easycare_backend.service.extraction.HandoverCareContext;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionDraft;
import com.oreodoble.easycare_backend.service.extraction.HandoverExtractionTypeHandler;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TaskExtractionHandler implements HandoverExtractionTypeHandler {

  private final ObjectMapper objectMapper;

  @Override
  public HandoverExtractionType type() {
    return HandoverExtractionType.TASK;
  }

  @Override
  public HandoverExtractionDraft parseItem(JsonNode item, HandoverCareContext context) {
    UUID taskId = parseUuid(text(item, "dailyTaskId"));
    String title = text(item, "title");
    DailyTask matched = null;
    if (taskId != null) {
      matched =
          context.tasks().stream().filter(t -> t.getId().equals(taskId)).findFirst().orElse(null);
    }
    if (matched == null && title != null && !title.isBlank()) {
      String normalized = normalize(title);
      matched =
          context.tasks().stream()
              .filter(t -> normalize(t.getTitle()).equals(normalized))
              .findFirst()
              .orElse(null);
      if (matched == null) {
        matched =
            context.tasks().stream()
                .filter(
                    t ->
                        normalize(t.getTitle()).contains(normalized)
                            || normalized.contains(normalize(t.getTitle())))
                .findFirst()
                .orElse(null);
      }
    }
    if (matched == null) {
      return null;
    }

    ObjectNode payload = objectMapper.createObjectNode();
    payload.put("dailyTaskId", matched.getId().toString());
    payload.put("title", matched.getTitle() != null ? matched.getTitle() : title);
    String notes = text(item, "notes");
    if (notes != null && !notes.isBlank()) {
      payload.put("notes", notes.trim());
    }

    HandoverExtractionDraft draft = new HandoverExtractionDraft();
    draft.setType(HandoverExtractionType.TASK);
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
    if (draft.getMatchedEntityId() == null) {
      return;
    }
    DailyTask task =
        context.tasks().stream()
            .filter(t -> t.getId().equals(draft.getMatchedEntityId()))
            .findFirst()
            .orElse(null);
    if (task != null && task.getStatus() != TaskStatus.PENDING) {
      draft.setStatus(HandoverExtractionStatus.DUPLICATE);
      draft.setDuplicateOfId(task.getId());
    }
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
