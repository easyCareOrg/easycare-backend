package com.oreodoble.easycare_backend.service.prescriptionscan;

import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.Prescription;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Deterministic catalog/pauta matching for prescription-scan drafts. Duplicate = same normalized
 * name + dose amount/unit + frequency hours against an active prescription.
 */
@Component
public class PrescriptionScanDeduper {

  public PrescriptionScanMedicationDraft apply(
      PrescriptionScanMedicationDraft draft,
      List<Medication> medications,
      List<Prescription> activePrescriptions) {
    if (draft == null || draft.name() == null) {
      return draft;
    }

    String nameKey = PrescriptionScanVisionNormalizer.normalizeNameKey(draft.name());
    Medication matchedMed = null;
    for (Medication med : medications) {
      if (nameKey.equals(PrescriptionScanVisionNormalizer.normalizeNameKey(med.getName()))) {
        matchedMed = med;
        break;
      }
    }

    Prescription matchedRx = null;
    for (Prescription rx : activePrescriptions) {
      if (rx.getMedication() == null) {
        continue;
      }
      String rxName =
          PrescriptionScanVisionNormalizer.normalizeNameKey(rx.getMedication().getName());
      if (!nameKey.equals(rxName)) {
        continue;
      }
      if (doseAndFrequencyMatch(draft, rx)) {
        matchedRx = rx;
        break;
      }
    }

    if (matchedRx != null) {
      return draft.withMatch(
          matchedMed != null ? matchedMed.getId() : matchedRx.getMedication().getId(),
          matchedRx.getId(),
          matchedRx.getId(),
          true);
    }
    if (matchedMed != null) {
      return draft.withMatch(matchedMed.getId(), null, null, false);
    }
    return draft;
  }

  private static boolean doseAndFrequencyMatch(
      PrescriptionScanMedicationDraft draft, Prescription rx) {
    if (draft.frequencyHours() == null
        || rx.getFrequencyHours() == null
        || !Objects.equals(draft.frequencyHours(), rx.getFrequencyHours())) {
      return false;
    }
    if (draft.doseAmount() == null || rx.getDoseAmount() == null) {
      return false;
    }
    if (draft.doseAmount().compareTo(rx.getDoseAmount()) != 0) {
      return false;
    }
    String draftUnit = PrescriptionScanVisionNormalizer.normalizeUnitKey(draft.doseUnit());
    String rxUnit = PrescriptionScanVisionNormalizer.normalizeUnitKey(rx.getDoseUnit());
    return !draftUnit.isEmpty() && draftUnit.equals(rxUnit);
  }

  /** Exposed for unit tests. */
  static boolean dosesEqual(BigDecimal a, BigDecimal b) {
    if (a == null || b == null) {
      return false;
    }
    return a.compareTo(b) == 0;
  }
}
