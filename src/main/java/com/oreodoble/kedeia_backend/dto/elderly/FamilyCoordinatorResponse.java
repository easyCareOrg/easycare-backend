package com.oreodoble.kedeia_backend.dto.elderly;

import com.oreodoble.kedeia_backend.model.enums.Role;
import java.util.UUID;

public record FamilyCoordinatorResponse(
    UUID userId,
    String firstName,
    String lastName,
    String email,
    Role role,
    UUID elderlyId) {}
