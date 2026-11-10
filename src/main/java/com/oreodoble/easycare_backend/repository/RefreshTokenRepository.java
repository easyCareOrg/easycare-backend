package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.RefreshToken;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

  @EntityGraph(attributePaths = "user")
  Optional<RefreshToken> findByTokenHash(String tokenHash);

  @Modifying
  @Query(
      "UPDATE RefreshToken rt SET rt.revokedAt = :now "
          + "WHERE rt.user.id = :userId AND rt.revokedAt IS NULL")
  void revokeAllActiveByUserId(@Param("userId") UUID userId, @Param("now") LocalDateTime now);
}
