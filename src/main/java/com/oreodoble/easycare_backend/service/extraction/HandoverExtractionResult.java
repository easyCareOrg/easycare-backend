package com.oreodoble.easycare_backend.service.extraction;

import java.util.ArrayList;
import java.util.List;

public class HandoverExtractionResult {
  private String summary = "";
  private final List<HandoverExtractionDraft> items = new ArrayList<>();

  public String getSummary() {
    return summary;
  }

  public void setSummary(String summary) {
    this.summary = summary != null ? summary : "";
  }

  public List<HandoverExtractionDraft> getItems() {
    return items;
  }
}
