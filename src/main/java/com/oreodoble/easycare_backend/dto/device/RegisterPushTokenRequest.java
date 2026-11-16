package com.oreodoble.easycare_backend.dto.device;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterPushTokenRequest(
    @NotBlank @Size(max = 512) String expoPushToken, @NotBlank @Size(max = 32) String platform) {}
