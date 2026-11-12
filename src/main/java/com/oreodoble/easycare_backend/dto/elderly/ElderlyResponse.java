package com.oreodoble.easycare_backend.dto.elderly;

import java.time.LocalDate;
import java.util.UUID;

public record ElderlyResponse(
    UUID id,
    String firstName,
    String lastName,
    LocalDate birthDate,
    String bloodType,
    String allergies,
    String sipNumber,
    String pathologies,
    String doctorName,
    String doctorPhone) {}
