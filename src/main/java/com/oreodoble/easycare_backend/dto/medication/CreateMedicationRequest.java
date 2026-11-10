package com.oreodoble.easycare_backend.dto.medication;

import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateMedicationRequest(
    @NotNull UUID id,
    @NotBlank @Size(max = 150) String name,
    @Size(max = 150) String activeIngredient,
    @NotNull MedicationFormat format) {

  public CreateMedicationRequest {
    name = name == null ? null : name.trim();
    activeIngredient =
        activeIngredient == null || activeIngredient.isBlank() ? null : activeIngredient.trim();
  }
}
