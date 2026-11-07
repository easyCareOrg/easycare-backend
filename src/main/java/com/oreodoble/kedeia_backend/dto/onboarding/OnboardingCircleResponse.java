package com.oreodoble.kedeia_backend.dto.onboarding;

import com.oreodoble.kedeia_backend.auth.dto.AuthResponse;
import com.oreodoble.kedeia_backend.model.enums.Role;
import java.util.Set;
import java.util.UUID;

public record OnboardingCircleResponse(
    UUID elderlyId, String elderlyFirstName, Set<Role> roles, AuthResponse auth) {}
