package com.oreodoble.care_backend.model;

import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "log_entries")
@Data
@NoArgsConstructor
public class LogEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Quién lo registra y sobre quién
    private String caregiverName;
    private String patientName;

    // Categorización rápida (Ej: "CONSTANTES", "MEDICACION", "ALIMENTACION", "INCIDENCIA")
    private String category;
    
    // El texto final (editado por el cuidador o extraído por la IA)
    @Column(columnDefinition = "TEXT")
    private String notes;

    // Para cumplir tu MVP: Guardar la transcripción en bruto dictada por voz
    @Column(columnDefinition = "TEXT")
    private String rawAudioTranscript;

    // Trazabilidad temporal
    private LocalDateTime recordedAt; // Cuándo ocurrió el evento (fecha del móvil)
    private LocalDateTime syncedAt = LocalDateTime.now(); // Cuándo llegó al servidor
}