package com.oreodoble.kedeia_backend.dto.medication;

import com.oreodoble.kedeia_backend.model.enums.MedicationFormat;
import java.util.UUID;

public record MedicationResponse(
    UUID id, UUID elderlyId, String name, String activeIngredient, MedicationFormat format) {}
