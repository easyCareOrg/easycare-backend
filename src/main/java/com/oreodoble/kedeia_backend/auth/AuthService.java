package com.oreodoble.kedeia_backend.auth;

import com.oreodoble.kedeia_backend.auth.dto.AuthResponse;
import com.oreodoble.kedeia_backend.auth.dto.LoginRequest;
import com.oreodoble.kedeia_backend.auth.dto.LogoutRequest;
import com.oreodoble.kedeia_backend.auth.dto.RefreshTokenRequest;
import com.oreodoble.kedeia_backend.auth.dto.RegisterRequest;
import com.oreodoble.kedeia_backend.model.RefreshToken;
import com.oreodoble.kedeia_backend.model.User;
import com.oreodoble.kedeia_backend.repository.RefreshTokenRepository;
import com.oreodoble.kedeia_backend.repository.UserRepository;
import com.oreodoble.kedeia_backend.security.JwtService;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AuthService {

  private static final int REFRESH_TOKEN_BYTES = 32;
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();

  private final UserRepository userRepository;
  private final RefreshTokenRepository refreshTokenRepository;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final AuthenticationManager authenticationManager;

  @Value("${app.jwt.refresh-expiration-ms:2592000000}")
  private long refreshExpirationMs = 2_592_000_000L;

  @Value("${app.jwt.refresh-grace-period-ms:60000}")
  private long refreshGracePeriodMs = 60_000L;

  @Transactional
  public AuthResponse register(RegisterRequest request) {
    String normalizedEmail = request.email().toLowerCase().trim();
    if (userRepository.existsByEmail(normalizedEmail)) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "El email ya está registrado");
    }

    User user =
        User.builder()
            .firstName(request.firstName())
            .lastName(request.lastName())
            .email(normalizedEmail)
            .passwordHash(passwordEncoder.encode(request.password()))
            .role(request.role())
            .build();

    User saved = userRepository.save(user);
    return issueTokensForUser(saved);
  }

  @Transactional
  public AuthResponse login(LoginRequest request) {
    Authentication authentication =
        authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(
                request.email().toLowerCase().trim(), request.password()));

    UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
    User user =
        userRepository
            .findById(principal.getId())
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no válido"));

    refreshTokenRepository.revokeAllActiveByUserId(
        user.getId(), LocalDateTime.now(ZoneOffset.UTC));
    return issueTokensForUser(user);
  }

  @Transactional(noRollbackFor = ResponseStatusException.class)
  public AuthResponse refresh(RefreshTokenRequest request) {
    if (request == null || request.refreshToken() == null || request.refreshToken().isBlank()) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token requerido");
    }

    String tokenHash = hashToken(request.refreshToken().trim());
    RefreshToken stored =
        refreshTokenRepository
            .findByTokenHash(tokenHash)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Sesión expirada o no válida"));

    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

    if (stored.getRevokedAt() != null) {
      if (isWithinGracePeriod(stored, now)) {
        revokeChildTokenIfPresent(stored.getReplacedByTokenHash(), now);
        AuthResponse response = issueTokensForUser(stored.getUser());
        stored.setReplacedByTokenHash(hashToken(response.refreshToken()));
        refreshTokenRepository.save(stored);
        return response;
      }

      refreshTokenRepository.revokeAllActiveByUserId(stored.getUser().getId(), now);
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesión expirada o revocada");
    }

    if (stored.getExpiresAt().isBefore(now)) {
      stored.setRevokedAt(now);
      refreshTokenRepository.save(stored);
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "La sesión ha caducado");
    }

    AuthResponse response = issueTokensForUser(stored.getUser());
    stored.setRevokedAt(now);
    stored.setReplacedByTokenHash(hashToken(response.refreshToken()));
    refreshTokenRepository.save(stored);

    return response;
  }

  private boolean isWithinGracePeriod(RefreshToken token, LocalDateTime now) {
    if (token.getRevokedAt() == null || token.getReplacedByTokenHash() == null) {
      return false;
    }
    LocalDateTime graceDeadline =
        token.getRevokedAt().plus(Duration.ofMillis(refreshGracePeriodMs));
    return now.isBefore(graceDeadline);
  }

  private void revokeChildTokenIfPresent(String childTokenHash, LocalDateTime now) {
    if (childTokenHash == null) {
      return;
    }
    refreshTokenRepository
        .findByTokenHash(childTokenHash)
        .ifPresent(
            child -> {
              if (child.getRevokedAt() == null) {
                child.setRevokedAt(now);
                refreshTokenRepository.save(child);
              }
            });
  }

  @Transactional
  public void logout(LogoutRequest request) {
    if (request == null || request.refreshToken() == null || request.refreshToken().isBlank()) {
      return;
    }

    String tokenHash = hashToken(request.refreshToken().trim());
    refreshTokenRepository
        .findByTokenHash(tokenHash)
        .ifPresent(
            token -> {
              if (token.getRevokedAt() == null) {
                token.setRevokedAt(LocalDateTime.now(ZoneOffset.UTC));
                refreshTokenRepository.save(token);
              }
            });
  }

  private AuthResponse issueTokensForUser(User user) {
    UserPrincipal principal = new UserPrincipal(user);
    String accessToken = jwtService.generateToken(principal);
    String rawRefreshToken = createRefreshToken(user);

    return AuthResponse.of(
        accessToken,
        rawRefreshToken,
        user.getId(),
        user.getEmail(),
        user.getFirstName(),
        user.getLastName(),
        user.getRole());
  }

  private String createRefreshToken(User user) {
    byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
    SECURE_RANDOM.nextBytes(bytes);
    String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
    RefreshToken entity =
        RefreshToken.builder()
            .tokenHash(hashToken(rawToken))
            .user(user)
            .createdAt(now)
            .expiresAt(now.plus(Duration.ofMillis(refreshExpirationMs)))
            .build();
    refreshTokenRepository.save(entity);
    return rawToken;
  }

  static String hashToken(String rawToken) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hashed);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Algoritmo SHA-256 no disponible", e);
    }
  }
}
