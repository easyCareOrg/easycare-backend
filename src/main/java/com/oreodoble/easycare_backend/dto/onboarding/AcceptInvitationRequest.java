package com.oreodoble.easycare_backend.dto.onboarding;

import jakarta.validation.constraints.NotBlank;

public record AcceptInvitationRequest(
    @NotBlank(message = "El código de invitación es obligatorio") String code) {}
