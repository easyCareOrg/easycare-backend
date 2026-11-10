package com.oreodoble.easycare_backend.dto.onboarding;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;

public record CreateCircleRequest(
    @NotBlank(message = "El nombre es obligatorio") String firstName,
    @NotBlank(message = "El apellido es obligatorio") String lastName,
    LocalDate birthDate,
    String bloodType,
    String allergies,
    boolean alsoCaregiver) {}
