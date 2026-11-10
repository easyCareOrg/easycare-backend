package com.oreodoble.easycare_backend.dto.onboarding;

import com.oreodoble.easycare_backend.model.enums.Role;
import jakarta.validation.constraints.NotEmpty;
import java.util.Set;

public record CreateInvitationRequest(
    @NotEmpty(message = "Debes indicar al menos un rol") Set<Role> roles) {}
