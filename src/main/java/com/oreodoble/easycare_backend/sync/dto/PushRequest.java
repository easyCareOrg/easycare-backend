package com.oreodoble.easycare_backend.sync.dto;

import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PushRequest {
  private Map<String, TableChanges> changes;
  private Long lastPulledAt;
}
