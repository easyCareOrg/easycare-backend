package com.oreodoble.easycare_backend.service.prescriptionscan;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.PrescriptionScan;
import com.oreodoble.easycare_backend.model.PrescriptionScanItem;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanItemStatus;
import com.oreodoble.easycare_backend.repository.MedicationRepository;
import com.oreodoble.easycare_backend.repository.PrescriptionRepository;
import com.oreodoble.easycare_backend.repository.PrescriptionScanItemRepository;
import com.oreodoble.easycare_backend.service.GroqVisionClient;
import com.oreodoble.easycare_backend.service.SupportedLanguage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PrescriptionScanExtractionService {

  static final String SYSTEM_PROMPT =
      """
      Eres un asistente de apoyo administrativo para digitalizar hojas de tratamiento \
      o recetas médicas en papel (en español, catalán o inglés). NO eres un dispositivo sanitario: \
      no calcules dosis, no detectes interacciones y no des consejos clínicos.

      Extrae SOLO lo que se lea con claridad en la imagen. Si un dato no aparece o no es \
      legible con certeza, usa null (nunca inventes).

      Responde ÚNICAMENTE con un JSON object con esta forma:
      {
        "medications": [
          {
            "name": "string|null",
            "activeIngredient": "string|null",
            "format": "PILL|LIQUID|INJECTION|DROPS|null",
            "doseAmount": number|null,
            "doseUnit": "string|null",
            "frequencyHours": number|null,
            "intakeTime": "HH:mm|null",
            "startDate": "yyyy-MM-dd|null",
            "endDate": "yyyy-MM-dd|null",
            "instructions": "string|null",
            "via": "string|null",
            "confidence": number|null
          }
        ]
      }

      Reglas:
      - Detecta y separa TODOS los medicamentos visibles en la misma hoja (pueden estar en español, \
        catalán o inglés).
      - format: comprimido/pastilla/cápsula/comprimit/càpsula/tablet/pill/capsule→PILL; \
        jarabe/líquido/solución/xarop/líquid/syrup/liquid/solution→LIQUID; \
        inyección/inyectable/injecció/injection→INJECTION; \
        gotas/colirio/gotes/col·liri/drops→DROPS.
      - frequencyHours: intervalo en horas (p.ej. cada 8 h / cada 8 hores / every 8 hours → 8). \
        Si solo dice "1-0-1" u otro esquema sin horas claras, deja frequencyHours null e incluye \
        el texto en instructions.
      - intakeTime: solo si hay una hora ancla explícita; si no, null.
      - via (vía de administración: oral/tópica/topical/etc.) opcional; el sistema la volcará a instructions.
      - Idioma de salida: redacta "instructions" y "via" en el idioma de salida solicitado si se indica; \
        si no se especifica, mantén el idioma original del documento. Conserva el nombre comercial \
        del medicamento ("name") tal como aparece en la receta.
      - Si la imagen está borrosa, cortada o no contiene medicación reconocible, devuelve \
        {"medications":[]}.
      """;

  static final String USER_PROMPT =
      "Analiza esta imagen de receta u hoja de tratamiento y extrae los medicamentos en JSON.";

  private final GroqVisionClient groqVisionClient;
  private final PrescriptionScanVisionNormalizer normalizer;
  private final PrescriptionScanDeduper deduper;
  private final MedicationRepository medicationRepository;
  private final PrescriptionRepository prescriptionRepository;
  private final PrescriptionScanItemRepository itemRepository;
  private final ObjectMapper objectMapper;

  /**
   * Calls Groq vision and normalizes drafts. Must run OUTSIDE any database transaction so
   * PostgreSQL {@code CURRENT_TIMESTAMP} on subsequent inserts reflects completion time (not the
   * pre-Groq transaction start) and no DB connection is held during the HTTP call.
   */
  public List<PrescriptionScanMedicationDraft> extractDrafts(String imageDeliveryUrl) {
    return extractDrafts(imageDeliveryUrl, null);
  }

  public List<PrescriptionScanMedicationDraft> extractDrafts(
      String imageDeliveryUrl, SupportedLanguage language) {
    String userPrompt = buildUserPrompt(language);
    String rawJson = groqVisionClient.extractJson(SYSTEM_PROMPT, userPrompt, imageDeliveryUrl);
    return normalizer.parseMedications(rawJson, language);
  }

  private static String buildUserPrompt(SupportedLanguage language) {
    if (language == null) {
      return USER_PROMPT;
    }
    return USER_PROMPT
        + " Idioma de salida para instructions y via: "
        + language.promptName()
        + " ("
        + language.code()
        + ").";
  }

  /**
   * Dedupes normalized drafts against local eMAR catalog and replaces prior items inside a short
   * transaction.
   *
   * @return number of medication drafts persisted (0 ⇒ unreadable / empty)
   */
  public int persistDrafts(PrescriptionScan scan, List<PrescriptionScanMedicationDraft> drafts) {
    UUID elderlyId = scan.getElderly().getId();
    List<Medication> medications = medicationRepository.findAllByElderlyIdOrderByNameAsc(elderlyId);
    List<Prescription> active =
        prescriptionRepository.findActiveWithMedicationByElderlyId(elderlyId);

    itemRepository.softDeleteByPrescriptionScanId(scan.getId());

    int count = 0;
    for (PrescriptionScanMedicationDraft draft : drafts) {
      PrescriptionScanMedicationDraft matched = deduper.apply(draft, medications, active);
      persistItem(scan, matched);
      count++;
    }
    return count;
  }

  /**
   * Calls Groq vision, normalizes, dedupes against local eMAR catalog, replaces prior items.
   *
   * @return number of medication drafts persisted (0 ⇒ unreadable / empty)
   */
  public int extractAndPersist(PrescriptionScan scan, String imageDeliveryUrl) {
    return persistDrafts(scan, extractDrafts(imageDeliveryUrl));
  }

  private void persistItem(PrescriptionScan scan, PrescriptionScanMedicationDraft draft) {
    try {
      String payload = objectMapper.writeValueAsString(toPayloadMap(draft));
      PrescriptionScanItem item =
          PrescriptionScanItem.builder()
              .prescriptionScan(scan)
              .elderly(scan.getElderly())
              .status(
                  draft.duplicate()
                      ? PrescriptionScanItemStatus.DUPLICATE
                      : PrescriptionScanItemStatus.PENDING_REVIEW)
              .payloadJson(payload)
              .matchedMedicationId(draft.matchedMedicationId())
              .matchedPrescriptionId(draft.matchedPrescriptionId())
              .duplicateOfId(draft.duplicateOfId())
              .confidence(draft.confidence())
              .build();
      itemRepository.save(item);
    } catch (Exception e) {
      throw new IllegalStateException("No se pudo persistir el ítem del escaneo", e);
    }
  }

  static Map<String, Object> toPayloadMap(PrescriptionScanMedicationDraft draft) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("name", draft.name());
    map.put("activeIngredient", draft.activeIngredient());
    map.put("format", draft.format() == null ? null : draft.format().name());
    map.put("doseAmount", draft.doseAmount());
    map.put("doseUnit", draft.doseUnit());
    map.put("frequencyHours", draft.frequencyHours());
    map.put("intakeTime", draft.intakeTime());
    map.put("startDate", draft.startDate() == null ? null : draft.startDate().toString());
    map.put("endDate", draft.endDate() == null ? null : draft.endDate().toString());
    map.put("instructions", draft.instructions());
    return map;
  }
}
