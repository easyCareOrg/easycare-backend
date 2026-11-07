package com.oreodoble.kedeia_backend.dto.onboarding;

import com.oreodoble.kedeia_backend.model.enums.Role;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

public record InvitationResponse(
    UUID id,
    String code,
    UUID elderlyId,
    String elderlyName,
    Set<Role> roles,
    LocalDateTime expiresAt) {}
