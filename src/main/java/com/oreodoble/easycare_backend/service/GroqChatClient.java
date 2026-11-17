package com.oreodoble.easycare_backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oreodoble.easycare_backend.config.GroqProperties;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Slf4j
@Component
@RequiredArgsConstructor
public class GroqChatClient {

  private final WebClient.Builder webClientBuilder;
  private final GroqProperties groqProperties;
  private final ObjectMapper objectMapper;

  public String chatJson(String systemPrompt, String userPrompt) {
    if (groqProperties.apiKey() == null || groqProperties.apiKey().isBlank()) {
      throw new IllegalStateException("GROQ_API_KEY no configurada");
    }

    Map<String, Object> body =
        Map.of(
            "model",
            groqProperties.extractionModel() != null && !groqProperties.extractionModel().isBlank()
                ? groqProperties.extractionModel()
                : "openai/gpt-oss-20b",
            "temperature",
            0.1,
            "response_format",
            Map.of("type", "json_object"),
            "messages",
            List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));

    @SuppressWarnings("unchecked")
    Map<String, Object> response =
        webClientBuilder
            .build()
            .post()
            .uri(groqProperties.baseUrl() + "/openai/v1/chat/completions")
            .header("Authorization", "Bearer " + groqProperties.apiKey())
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(body)
            .retrieve()
            .bodyToMono(Map.class)
            .block();

    if (response == null) {
      throw new IllegalStateException("Groq chat no devolvió respuesta");
    }

    try {
      JsonNode root = objectMapper.valueToTree(response);
      JsonNode content = root.path("choices").path(0).path("message").path("content");
      if (content.isMissingNode() || content.asText().isBlank()) {
        throw new IllegalStateException("Groq chat sin contenido");
      }
      return content.asText();
    } catch (IllegalStateException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException("No se pudo parsear la respuesta de Groq chat", e);
    }
  }
}
