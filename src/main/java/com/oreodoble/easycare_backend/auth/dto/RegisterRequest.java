package com.oreodoble.easycare_backend.auth.dto;

import com.oreodoble.easycare_backend.model.enums.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
    @NotBlank(message = "El nombre es obligatorio") String firstName,
    @NotBlank(message = "El apellido es obligatorio") String lastName,
    @NotBlank(message = "El email es obligatorio") @Email(message = "Email no válido") String email,
    @NotBlank(message = "La contraseña es obligatoria")
        @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
        String password,
    /**
     * Null for unified onboarding; when present, legacy accounts are treated as already onboarded.
     */
    Role role) {}
