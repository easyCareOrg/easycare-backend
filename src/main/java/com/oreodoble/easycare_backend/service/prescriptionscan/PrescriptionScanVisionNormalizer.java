package com.oreodoble.easycare_backend.service.prescriptionscan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import com.oreodoble.easycare_backend.service.SupportedLanguage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Parses Groq vision JSON into normalized eMAR-aligned medication drafts. Missing/unreadable fields
 * become {@code null} (client shows "No detectado"). {@code startDate} defaults to today (Madrid)
 * when absent.
 */
@Component
@RequiredArgsConstructor
public class PrescriptionScanVisionNormalizer {

  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
  private static final Set<String> VALID_FORMATS = Set.of("PILL", "LIQUID", "INJECTION", "DROPS");
  private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

  private final ObjectMapper objectMapper;

  public List<PrescriptionScanMedicationDraft> parseMedications(String rawJson) {
    return parseMedications(rawJson, null);
  }

  public List<PrescriptionScanMedicationDraft> parseMedications(
      String rawJson, SupportedLanguage language) {
    if (rawJson == null || rawJson.isBlank()) {
      return List.of();
    }
    try {
      JsonNode root = objectMapper.readTree(rawJson);
      JsonNode meds = root.path("medications");
      if (!meds.isArray()) {
        // Allow a single medication object at root
        if (root.has("name") || root.has("doseAmount")) {
          PrescriptionScanMedicationDraft one = normalizeNode(root, language);
          return one == null ? List.of() : List.of(one);
        }
        return List.of();
      }
      List<PrescriptionScanMedicationDraft> out = new ArrayList<>();
      for (JsonNode node : meds) {
        PrescriptionScanMedicationDraft draft = normalizeNode(node, language);
        if (draft != null) {
          out.add(draft);
        }
      }
      return out;
    } catch (Exception e) {
      throw new IllegalStateException("JSON de visión inválido", e);
    }
  }

  private PrescriptionScanMedicationDraft normalizeNode(JsonNode node, SupportedLanguage language) {
    if (node == null || node.isNull()) {
      return null;
    }
    String name = blankToNull(text(node, "name"));
    // Skip rows without any drug name — not a usable medication draft.
    if (name == null) {
      return null;
    }

    String activeIngredient = blankToNull(text(node, "activeIngredient"));
    MedicationFormat format = parseFormat(text(node, "format"));
    BigDecimal doseAmount = parseDecimal(node.get("doseAmount"));
    String doseUnit = blankToNull(text(node, "doseUnit"));
    Integer frequencyHours = parsePositiveInt(node.get("frequencyHours"));
    String intakeTime = normalizeIntakeTime(text(node, "intakeTime"));
    LocalDate startDate = parseDate(text(node, "startDate"));
    if (startDate == null) {
      startDate = LocalDate.now(MADRID);
    }
    LocalDate endDate = parseDate(text(node, "endDate"));
    String instructions = blankToNull(text(node, "instructions"));
    // Fold free-text "vía" into instructions when present (eMAR has format, not route).
    String via = blankToNull(text(node, "via"));
    if (via == null) {
      via = blankToNull(text(node, "route"));
    }
    if (via != null) {
      String routeLabel = routeLabel(language);
      instructions =
          instructions == null ? routeLabel + via : instructions + " | " + routeLabel + via;
    }
    Float confidence = parseFloat(node.get("confidence"));

    return new PrescriptionScanMedicationDraft(
        name,
        activeIngredient,
        format,
        doseAmount,
        doseUnit,
        frequencyHours,
        intakeTime,
        startDate,
        endDate,
        instructions,
        confidence,
        null,
        null,
        null,
        false);
  }

  static String normalizeNameKey(String name) {
    if (name == null) {
      return "";
    }
    return name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
  }

  static String normalizeUnitKey(String unit) {
    if (unit == null) {
      return "";
    }
    return unit.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
  }

  private static String text(JsonNode node, String field) {
    JsonNode v = node.get(field);
    if (v == null || v.isNull()) {
      return null;
    }
    return v.asText();
  }

  private static String routeLabel(SupportedLanguage language) {
    if (language == SupportedLanguage.EN) {
      return "Route: ";
    }
    if (language == SupportedLanguage.CA) {
      return "Via: ";
    }
    return "Vía: ";
  }

  private static String blankToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    if (trimmed.isEmpty()
        || "null".equalsIgnoreCase(trimmed)
        || "no detectado".equalsIgnoreCase(trimmed)
        || "no detectat".equalsIgnoreCase(trimmed)
        || "not detected".equalsIgnoreCase(trimmed)
        || "desconocido".equalsIgnoreCase(trimmed)
        || "desconegut".equalsIgnoreCase(trimmed)
        || "none".equalsIgnoreCase(trimmed)
        || "n/a".equalsIgnoreCase(trimmed)
        || "unknown".equalsIgnoreCase(trimmed)) {
      return null;
    }
    return trimmed;
  }

  private static MedicationFormat parseFormat(String raw) {
    String value = blankToNull(raw);
    if (value == null) {
      return null;
    }
    String upper = value.trim().toUpperCase(Locale.ROOT);
    // Map common Spanish / Catalan / English OCR variants.
    upper =
        switch (upper) {
          case "COMPRIMIDO",
                  "COMPRIMIDOS",
                  "PASTILLA",
                  "PASTILLAS",
                  "TABLETA",
                  "TABLETAS",
                  "CAPSULA",
                  "CÁPSULA",
                  "CAPSULAS",
                  "CÁPSULAS",
                  "COMPRIMIT",
                  "COMPRIMITS",
                  "CÀPSULA",
                  "CÀPSULES",
                  "PILLS",
                  "TABLET",
                  "TABLETS",
                  "CAPSULE",
                  "CAPSULES",
                  "CAPLET",
                  "CAPLETS" ->
              "PILL";
          case "JARABE",
                  "SOLUCION",
                  "SOLUCIÓN",
                  "LIQUIDO",
                  "LÍQUIDO",
                  "SUSPENSION",
                  "SUSPENSIÓN",
                  "XAROP",
                  "SOLUCIO",
                  "SOLUCIÓ",
                  "LÍQUID",
                  "SYRUP",
                  "SOLUTION",
                  "ORAL SOLUTION" ->
              "LIQUID";
          case "INYECCION",
                  "INYECCIÓN",
                  "INYECTABLE",
                  "INJECCIO",
                  "INJECCIÓ",
                  "INJECTABLE",
                  "INJECTABLES",
                  "INJECTIONS",
                  "SHOT" ->
              "INJECTION";
          case "GOTAS", "COLIRIO", "GOTES", "COL·LIRI", "DROP", "EYE DROPS", "ORAL DROPS" ->
              "DROPS";
          default -> upper;
        };
    if (!VALID_FORMATS.contains(upper)) {
      return null;
    }
    return MedicationFormat.valueOf(upper);
  }

  private static BigDecimal parseDecimal(JsonNode node) {
    if (node == null || node.isNull()) {
      return null;
    }
    try {
      if (node.isNumber()) {
        BigDecimal v = node.decimalValue();
        return v.signum() > 0 ? v.stripTrailingZeros() : null;
      }
      String raw = blankToNull(node.asText());
      if (raw == null) {
        return null;
      }
      BigDecimal v = new BigDecimal(raw.replace(',', '.')).setScale(3, RoundingMode.HALF_UP);
      return v.signum() > 0 ? v.stripTrailingZeros() : null;
    } catch (Exception e) {
      return null;
    }
  }

  private static Integer parsePositiveInt(JsonNode node) {
    if (node == null || node.isNull()) {
      return null;
    }
    try {
      int v = node.isNumber() ? node.asInt() : Integer.parseInt(blankToNull(node.asText()));
      return v >= 1 && v <= 168 ? v : null;
    } catch (Exception e) {
      return null;
    }
  }

  private static Float parseFloat(JsonNode node) {
    if (node == null || node.isNull()) {
      return null;
    }
    try {
      float v = node.isNumber() ? node.floatValue() : Float.parseFloat(node.asText());
      if (Float.isNaN(v) || v < 0f || v > 1f) {
        return null;
      }
      return v;
    } catch (Exception e) {
      return null;
    }
  }

  private static LocalDate parseDate(String raw) {
    String value = blankToNull(raw);
    if (value == null) {
      return null;
    }
    try {
      return LocalDate.parse(value, ISO_DATE);
    } catch (DateTimeParseException e) {
      return null;
    }
  }

  /** Accepts {@code HH:mm} or {@code HH:mm:ss}; returns {@code HH:mm} or null. */
  private static String normalizeIntakeTime(String raw) {
    String value = blankToNull(raw);
    if (value == null) {
      return null;
    }
    if (value.matches("^\\d{1,2}:\\d{2}$")) {
      String[] parts = value.split(":");
      int h = Integer.parseInt(parts[0]);
      int m = Integer.parseInt(parts[1]);
      if (h < 0 || h > 23 || m < 0 || m > 59) {
        return null;
      }
      return String.format(Locale.ROOT, "%02d:%02d", h, m);
    }
    if (value.matches("^\\d{1,2}:\\d{2}:\\d{2}$")) {
      return normalizeIntakeTime(value.substring(0, value.lastIndexOf(':')));
    }
    return null;
  }
}
