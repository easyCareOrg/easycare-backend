package com.oreodoble.kedeia_backend.sync.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PullRequest {
  /** Epoch millis. Null means initial full sync for the caller's scope. */
  private Long lastPulledAt;
}
