package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.DevicePushToken;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DevicePushTokenRepository extends JpaRepository<DevicePushToken, UUID> {

  List<DevicePushToken> findByUserIdIn(List<UUID> userIds);

  Optional<DevicePushToken> findByExpoPushToken(String expoPushToken);

  List<DevicePushToken> findByUserId(UUID userId);
}
