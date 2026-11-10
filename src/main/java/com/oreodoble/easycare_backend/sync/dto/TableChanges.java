package com.oreodoble.easycare_backend.sync.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TableChanges {

  @Builder.Default private List<Map<String, Object>> created = new ArrayList<>();

  @Builder.Default private List<Map<String, Object>> updated = new ArrayList<>();

  @Builder.Default private List<String> deleted = new ArrayList<>();

  public static TableChanges empty() {
    return TableChanges.builder().build();
  }
}
