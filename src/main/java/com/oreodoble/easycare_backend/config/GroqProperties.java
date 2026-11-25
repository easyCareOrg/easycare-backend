package com.oreodoble.easycare_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.groq")
public record GroqProperties(
    String apiKey,
    String baseUrl,
    String transcriptionModel,
    String extractionModel,
    String visionModel) {}
