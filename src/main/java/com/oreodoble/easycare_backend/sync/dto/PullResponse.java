package com.oreodoble.easycare_backend.sync.dto;

import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PullResponse {
  private Map<String, TableChanges> changes;
  private long timestamp;
}
