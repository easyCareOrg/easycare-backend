package com.oreodoble.easycare_backend.service.extraction;

import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import java.util.UUID;

/** In-memory draft before persistence. */
public class HandoverExtractionDraft {
  private HandoverExtractionType type;
  private HandoverExtractionStatus status = HandoverExtractionStatus.PENDING_REVIEW;
  private String payloadJson;
  private UUID matchedEntityId;
  private UUID duplicateOfId;
  private String sourceExcerpt;
  private Float confidence;

  public HandoverExtractionType getType() {
    return type;
  }

  public void setType(HandoverExtractionType type) {
    this.type = type;
  }

  public HandoverExtractionStatus getStatus() {
    return status;
  }

  public void setStatus(HandoverExtractionStatus status) {
    this.status = status;
  }

  public String getPayloadJson() {
    return payloadJson;
  }

  public void setPayloadJson(String payloadJson) {
    this.payloadJson = payloadJson;
  }

  public UUID getMatchedEntityId() {
    return matchedEntityId;
  }

  public void setMatchedEntityId(UUID matchedEntityId) {
    this.matchedEntityId = matchedEntityId;
  }

  public UUID getDuplicateOfId() {
    return duplicateOfId;
  }

  public void setDuplicateOfId(UUID duplicateOfId) {
    this.duplicateOfId = duplicateOfId;
  }

  public String getSourceExcerpt() {
    return sourceExcerpt;
  }

  public void setSourceExcerpt(String sourceExcerpt) {
    this.sourceExcerpt = sourceExcerpt;
  }

  public Float getConfidence() {
    return confidence;
  }

  public void setConfidence(Float confidence) {
    this.confidence = confidence;
  }
}
