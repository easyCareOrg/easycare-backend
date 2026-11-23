package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.DevicePushToken;
import com.oreodoble.easycare_backend.repository.DevicePushTokenRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExpoPushService {

  private static final String EXPO_PUSH_URL = "https://exp.host/--/api/v2/push/send";

  private final WebClient.Builder webClientBuilder;
  private final DevicePushTokenRepository tokenRepository;

  public void sendCareAlert(
      UUID alertId,
      UUID elderlyId,
      String type,
      String priority,
      String title,
      String body,
      List<UUID> recipientUserIds) {
    if (recipientUserIds == null || recipientUserIds.isEmpty()) {
      return;
    }
    List<DevicePushToken> tokens = tokenRepository.findByUserIdIn(recipientUserIds);
    if (tokens.isEmpty()) {
      return;
    }

    List<Map<String, Object>> messages = new ArrayList<>();
    for (DevicePushToken token : tokens) {
      Map<String, Object> data = new HashMap<>();
      data.put("alertId", alertId.toString());
      data.put("elderlyId", elderlyId.toString());
      data.put("type", type);
      data.put("priority", priority);

      Map<String, Object> message = new HashMap<>();
      message.put("to", token.getExpoPushToken());
      message.put("title", title);
      message.put("body", body);
      message.put("sound", "default");
      message.put("priority", "high");
      message.put("channelId", "care-alerts");
      message.put("data", data);
      messages.add(message);
    }

    sendBatch(messages, "alert " + alertId);
  }

  public void sendFamilyChatMessage(
      UUID messageId,
      UUID elderlyId,
      String title,
      String body,
      List<UUID> recipientUserIds) {
    if (recipientUserIds == null || recipientUserIds.isEmpty()) {
      return;
    }
    List<DevicePushToken> tokens = tokenRepository.findByUserIdIn(recipientUserIds);
    if (tokens.isEmpty()) {
      return;
    }

    String collapseId = "family-chat-" + elderlyId;
    List<Map<String, Object>> messages = new ArrayList<>();
    for (DevicePushToken token : tokens) {
      Map<String, Object> data = new HashMap<>();
      data.put("type", "FAMILY_CHAT");
      data.put("elderlyId", elderlyId.toString());
      data.put("messageId", messageId.toString());

      Map<String, Object> message = new HashMap<>();
      message.put("to", token.getExpoPushToken());
      message.put("title", title);
      message.put("body", body);
      message.put("sound", "default");
      message.put("priority", "high");
      message.put("channelId", "care-messages");
      message.put("collapseId", collapseId);
      message.put("data", data);
      messages.add(message);
    }

    sendBatch(messages, "family chat " + messageId);
  }

  private void sendBatch(List<Map<String, Object>> messages, String context) {
    try {
      webClientBuilder
          .build()
          .post()
          .uri(EXPO_PUSH_URL)
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON)
          .bodyValue(messages.size() == 1 ? messages.getFirst() : messages)
          .retrieve()
          .bodyToMono(String.class)
          .block();
    } catch (Exception ex) {
      log.warn("Failed to send Expo push for {}: {}", context, ex.getMessage());
    }
  }
}
