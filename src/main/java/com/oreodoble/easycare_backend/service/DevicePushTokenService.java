package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.DevicePushToken;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.repository.DevicePushTokenRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class DevicePushTokenService {

  private final DevicePushTokenRepository tokenRepository;
  private final UserRepository userRepository;

  @Transactional
  public void register(UUID userId, String expoPushToken, String platform) {
    String token = expoPushToken.trim();
    String plat = platform.trim().toLowerCase();
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

    tokenRepository
        .findByExpoPushToken(token)
        .ifPresentOrElse(
            existing -> {
              existing.setUser(user);
              existing.setPlatform(plat);
              tokenRepository.save(existing);
            },
            () ->
                tokenRepository.save(
                    DevicePushToken.builder()
                        .user(user)
                        .expoPushToken(token)
                        .platform(plat)
                        .build()));
  }

  @Transactional
  public void unregister(UUID userId, String expoPushToken) {
    tokenRepository
        .findByExpoPushToken(expoPushToken.trim())
        .filter(token -> token.getUser() != null && userId.equals(token.getUser().getId()))
        .ifPresent(tokenRepository::delete);
  }

  @Transactional
  public void unregisterAllForUser(UUID userId) {
    List<DevicePushToken> tokens = tokenRepository.findByUserId(userId);
    tokenRepository.deleteAll(tokens);
  }
}
