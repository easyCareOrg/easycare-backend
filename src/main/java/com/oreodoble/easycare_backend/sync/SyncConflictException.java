package com.oreodoble.easycare_backend.sync;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

public class SyncConflictException extends RuntimeException {
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Conflict(
      String table, String id, boolean deleted, Map<String, Object> canonical, String reason) {
    public Conflict(String table, String id, boolean deleted) {
      this(table, id, deleted, null, null);
    }
  }

  private final List<Conflict> conflicts;

  public SyncConflictException(List<Conflict> conflicts) {
    super("Los datos cambiaron en el servidor. Descarga los cambios y reintenta.");
    this.conflicts = List.copyOf(conflicts);
  }

  public List<Conflict> getConflicts() {
    return conflicts;
  }
}
