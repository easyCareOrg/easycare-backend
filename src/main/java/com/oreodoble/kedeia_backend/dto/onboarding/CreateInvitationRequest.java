package com.oreodoble.kedeia_backend.dto.onboarding;

import com.oreodoble.kedeia_backend.model.enums.Role;
import jakarta.validation.constraints.NotEmpty;
import java.util.Set;

public record CreateInvitationRequest(
    @NotEmpty(message = "Debes indicar al menos un rol") Set<Role> roles) {}
