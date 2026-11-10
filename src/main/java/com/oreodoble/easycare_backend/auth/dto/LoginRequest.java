package com.oreodoble.easycare_backend.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
    @NotBlank(message = "El email es obligatorio") @Email(message = "Email no válido") String email,
    @NotBlank(message = "La contraseña es obligatoria") String password) {}
