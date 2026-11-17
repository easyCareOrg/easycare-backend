package com.oreodoble.easycare_backend.model.enums;

/**
 * Types of structured items extracted from a handover transcript. MVP handlers exist for TASK,
 * INCIDENT, MEDICATION_LOG and VITAL_SIGN. NOTE (and others) are reserved for future wiring.
 */
public enum HandoverExtractionType {
  TASK,
  INCIDENT,
  MEDICATION_LOG,
  VITAL_SIGN,
  NOTE
}
