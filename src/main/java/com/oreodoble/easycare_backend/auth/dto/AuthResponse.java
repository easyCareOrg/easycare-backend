package com.oreodoble.easycare_backend.auth.dto;

import com.oreodoble.easycare_backend.model.enums.Role;
import java.util.UUID;

public record AuthResponse(
    String accessToken,
    String refreshToken,
    String tokenType,
    UUID userId,
    String email,
    String firstName,
    String lastName,
    Role role,
    boolean onboardingComplete) {

  public static AuthResponse of(
      String accessToken,
      String refreshToken,
      UUID userId,
      String email,
      String firstName,
      String lastName,
      Role role,
      boolean onboardingComplete) {
    return new AuthResponse(
        accessToken,
        refreshToken,
        "Bearer",
        userId,
        email,
        firstName,
        lastName,
        role,
        onboardingComplete);
  }
}
