package com.oreodoble.easycare_backend.service.extraction;

import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class HandoverExtractionRegistry {

  private final Map<HandoverExtractionType, HandoverExtractionTypeHandler> handlers =
      new EnumMap<>(HandoverExtractionType.class);

  public HandoverExtractionRegistry(List<HandoverExtractionTypeHandler> handlerList) {
    for (HandoverExtractionTypeHandler handler : handlerList) {
      handlers.put(handler.type(), handler);
    }
  }

  public Optional<HandoverExtractionTypeHandler> find(HandoverExtractionType type) {
    return Optional.ofNullable(handlers.get(type));
  }

  public List<HandoverExtractionTypeHandler> supportedHandlers() {
    return handlers.values().stream().filter(HandoverExtractionTypeHandler::supported).toList();
  }
}
