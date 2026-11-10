package com.oreodoble.easycare_backend.dto.onboarding;

import com.oreodoble.easycare_backend.auth.dto.AuthResponse;
import com.oreodoble.easycare_backend.model.enums.Role;
import java.util.Set;
import java.util.UUID;

public record OnboardingCircleResponse(
    UUID elderlyId, String elderlyFirstName, Set<Role> roles, AuthResponse auth) {}
