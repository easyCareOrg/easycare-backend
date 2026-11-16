package com.oreodoble.easycare_backend.dto.onboarding;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

public record CreateCircleRequest(
    @NotBlank(message = "El nombre es obligatorio") String firstName,
    @NotBlank(message = "El apellido es obligatorio") String lastName,
    LocalDate birthDate,
    String bloodType,
    String allergies,
    // Vacío/en blanco se admite (se guarda como null); con valor, solo dígitos.
    @Pattern(regexp = "\\s*(\\d+\\s*)?", message = "El número SIP solo puede contener dígitos")
        String sipNumber,
    String pathologies,
    String doctorName,
    String doctorPhone,
    boolean alsoCaregiver) {}
