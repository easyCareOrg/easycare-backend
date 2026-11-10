package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.config.GroqProperties;
import java.net.URI;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;

@Slf4j
@Component
@RequiredArgsConstructor
public class GroqTranscriptionClient {

  private final WebClient.Builder webClientBuilder;
  private final GroqProperties groqProperties;

  public String transcribeFromUrl(String audioUrl, String filenameHint) {
    byte[] audioBytes =
        webClientBuilder
            .build()
            .get()
            .uri(URI.create(audioUrl))
            .retrieve()
            .bodyToMono(byte[].class)
            .block();

    if (audioBytes == null || audioBytes.length == 0) {
      throw new IllegalStateException("No se pudo descargar el audio desde: " + audioUrl);
    }

    String filename =
        filenameHint != null && !filenameHint.isBlank() ? filenameHint : "handover-audio.m4a";

    MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
    bodyBuilder
        .part(
            "file",
            new ByteArrayResource(audioBytes) {
              @Override
              public String getFilename() {
                return filename;
              }
            })
        .contentType(MediaType.APPLICATION_OCTET_STREAM);
    bodyBuilder.part("model", groqProperties.transcriptionModel());

    @SuppressWarnings("unchecked")
    Map<String, Object> response =
        webClientBuilder
            .build()
            .post()
            .uri(groqProperties.baseUrl() + "/openai/v1/audio/transcriptions")
            .header("Authorization", "Bearer " + groqProperties.apiKey())
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
            .retrieve()
            .bodyToMono(Map.class)
            .block();

    if (response == null || response.get("text") == null) {
      throw new IllegalStateException("Groq no devolvió texto de transcripción");
    }
    return response.get("text").toString();
  }
}
