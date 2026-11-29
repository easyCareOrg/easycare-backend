package com.oreodoble.easycare_backend.service.extraction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.service.GroqChatClient;
import com.oreodoble.easycare_backend.service.SupportedLanguage;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class HandoverExtractionLlmService {

  private static final String SYSTEM_PROMPT =
      """
      Eres un asistente clínico de traspaso de turno (handover) para cuidadores.
      La transcripción y el catálogo pueden estar en español, catalán o inglés (o mezclados).
      Extraes SOLO hechos mencionados en la transcripción.
      Responde ÚNICAMENTE con JSON válido con esta forma:
      {
        "summary": "resumen breve en el idioma de salida indicado (o en el mismo idioma que la transcripción si no se indica)",
        "items": [
          {
            "type": "TASK|INCIDENT|MEDICATION_LOG|VITAL_SIGN",
            "dailyTaskId": "uuid opcional",
            "title": "titulo tarea opcional",
            "notes": "observacion opcional",
            "incidentType": "FALL|BEHAVIORAL_CHANGE|MEDICAL_SITUATION|OTHER",
            "severity": "LOW|MEDIUM|HIGH|CRITICAL",
            "description": "texto",
            "requiresMedicalAttention": false,
            "occurredAt": "ISO-8601 opcional",
            "prescriptionId": "uuid opcional",
            "medicationName": "nombre opcional",
            "scheduledTime": "epoch-ms o ISO-8601 opcional",
            "outcome": "ADMINISTERED|OMITTED|REFUSED",
            "reason": "opcional",
            "vitalType": "BLOOD_PRESSURE|HEART_RATE|TEMPERATURE|GLUCOSE|OXYGEN_SATURATION|WEIGHT",
            "valuePrimary": 0,
            "valueSecondary": 0,
            "unit": "opcional",
            "measuredAt": "ISO-8601 opcional",
            "sourceExcerpt": "fragmento corto literal de la transcripción",
            "confidence": 0.0
          }
        ]
      }
      Reglas:
      - Idioma de salida: redacta "summary" y los campos de texto libre ("notes", "description", "reason") \
        en el idioma de salida solicitado; si no se especifica ninguno, usa el mismo idioma de la transcripción \
        (español, catalán o inglés). Mantén "sourceExcerpt" literal tal como aparece en la transcripción.
      - TASK: solo tareas del catálogo (usa dailyTaskId). Empareja por significado aunque el idioma del audio \
        difiera del título de la tarea. No inventes tareas nuevas.
        Si el audio dice que se hizo una tarea PENDING, extráela igual (luego se confirmará como completada).
        No omitas una tarea solo porque ya existe en el catálogo: existir es el punto de partida.
      - MEDICATION_LOG: solo medicación del catálogo (usa prescriptionId). No inventes medicamentos.
      - INCIDENT y VITAL_SIGN: solo si se mencionan explícitamente.
      - Si no hay nada extraíble, items = [].
      """;

  private final GroqChatClient groqChatClient;
  private final ObjectMapper objectMapper;
  private final HandoverExtractionRegistry registry;

  public HandoverExtractionResult extract(String transcription, HandoverCareContext context) {
    return extract(transcription, context, null);
  }

  public HandoverExtractionResult extract(
      String transcription, HandoverCareContext context, SupportedLanguage language) {
    String userPrompt = buildUserPrompt(transcription, context, language);
    String raw = groqChatClient.chatJson(SYSTEM_PROMPT, userPrompt);
    return parseResponse(raw, context);
  }

  private String buildUserPrompt(
      String transcription, HandoverCareContext context, SupportedLanguage language) {
    StringBuilder sb = new StringBuilder();
    sb.append("Día del traspaso: ").append(context.day()).append("\n");
    if (language != null) {
      sb.append("Idioma de salida requerido: ")
          .append(language.promptName())
          .append(" (")
          .append(language.code())
          .append(")\n");
    } else {
      sb.append("Idioma de salida requerido: el mismo idioma que la transcripción (es/ca/en)\n");
    }
    sb.append("\nTranscripción:\n")
        .append(transcription == null ? "" : transcription)
        .append("\n\n");

    sb.append("Catálogo de tareas del día (usa estos IDs):\n");
    if (context.tasks().isEmpty()) {
      sb.append("- (ninguna)\n");
    } else {
      for (DailyTask task : context.tasks()) {
        sb.append("- id=")
            .append(task.getId())
            .append(" title=")
            .append(task.getTitle())
            .append(" status=")
            .append(task.getStatus())
            .append('\n');
      }
    }

    sb.append("\nCatálogo de prescripciones activas (usa estos IDs):\n");
    if (context.prescriptions().isEmpty()) {
      sb.append("- (ninguna)\n");
    } else {
      for (Prescription p : context.prescriptions()) {
        sb.append("- id=")
            .append(p.getId())
            .append(" medication=")
            .append(p.getMedication() != null ? p.getMedication().getName() : "?")
            .append(" intakeTime=")
            .append(p.getIntakeTime())
            .append(" dose=")
            .append(p.getDoseAmount())
            .append(' ')
            .append(p.getDoseUnit())
            .append('\n');
      }
    }
    return sb.toString();
  }

  private HandoverExtractionResult parseResponse(String raw, HandoverCareContext context) {
    HandoverExtractionResult result = new HandoverExtractionResult();
    try {
      JsonNode root = objectMapper.readTree(extractJsonObject(raw));
      if (root.hasNonNull("summary")) {
        result.setSummary(root.get("summary").asText("").trim());
      }
      JsonNode items = root.get("items");
      if (items == null || !items.isArray()) {
        return result;
      }
      for (JsonNode item : items) {
        String typeRaw = item.hasNonNull("type") ? item.get("type").asText() : null;
        HandoverExtractionType type = parseType(typeRaw);
        if (type == null) {
          log.debug("Ignoring unknown extraction type: {}", typeRaw);
          continue;
        }
        var handlerOpt = registry.find(type);
        if (handlerOpt.isEmpty() || !handlerOpt.get().supported()) {
          log.debug("Skipping unsupported extraction type: {}", type);
          continue;
        }
        HandoverExtractionDraft draft = handlerOpt.get().parseItem(item, context);
        if (draft != null) {
          result.getItems().add(draft);
        }
      }
    } catch (Exception e) {
      throw new IllegalStateException("No se pudo parsear el JSON de extracción", e);
    }
    return result;
  }

  private static HandoverExtractionType parseType(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return HandoverExtractionType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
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
}
