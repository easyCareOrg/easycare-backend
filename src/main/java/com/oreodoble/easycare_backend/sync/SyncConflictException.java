package com.oreodoble.easycare_backend.sync;

import java.util.List;

public class SyncConflictException extends RuntimeException {
  public record Conflict(String table, String id, boolean deleted) {}

  private final List<Conflict> conflicts;

  public SyncConflictException(List<Conflict> conflicts) {
    super("Los datos cambiaron en el servidor. Descarga los cambios y reintenta.");
    this.conflicts = List.copyOf(conflicts);
  }

  public List<Conflict> getConflicts() {
    return conflicts;
  }
}
