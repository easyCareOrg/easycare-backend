package com.oreodoble.easycare_backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oreodoble.easycare_backend.auth.dto.AuthResponse;
import com.oreodoble.easycare_backend.auth.dto.LoginRequest;
import com.oreodoble.easycare_backend.auth.dto.LogoutRequest;
import com.oreodoble.easycare_backend.auth.dto.RefreshTokenRequest;
import com.oreodoble.easycare_backend.auth.dto.RegisterRequest;
import com.oreodoble.easycare_backend.auth.google.GoogleIdTokenPayload;
import com.oreodoble.easycare_backend.auth.google.GoogleTokenVerifier;
import com.oreodoble.easycare_backend.model.RefreshToken;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.RefreshTokenRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import com.oreodoble.easycare_backend.security.JwtService;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

  @Mock private UserRepository userRepository;
  @Mock private RefreshTokenRepository refreshTokenRepository;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private JwtService jwtService;
  @Mock private AuthenticationManager authenticationManager;
  @Mock private GoogleTokenVerifier googleTokenVerifier;
  @InjectMocks private AuthService authService;

  @Test
  void registerIssuesAccessTokenAndHashedRefreshToken() {
    RegisterRequest request =
        new RegisterRequest(
            "Carlos", "Martínez", "carlos@easycare.com", "password123", Role.CAREGIVER);
    when(userRepository.existsByEmail("carlos@easycare.com")).thenReturn(false);
    when(passwordEncoder.encode("password123")).thenReturn("hashed-pw");
    when(userRepository.save(any(User.class)))
        .thenAnswer(
            inv -> {
              User u = inv.getArgument(0);
              u.setId(UUID.randomUUID());
              return u;
            });
    when(jwtService.generateToken(any(UserPrincipal.class))).thenReturn("jwt-access-1");

    AuthResponse response = authService.register(request);

    assertThat(response.accessToken()).isEqualTo("jwt-access-1");
    assertThat(response.refreshToken()).isNotBlank();
    assertThat(response.onboardingComplete()).isTrue();
    assertThat(response.role()).isEqualTo(Role.CAREGIVER);

    ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
    verify(refreshTokenRepository).save(captor.capture());
    assertThat(captor.getValue().getTokenHash())
        .isEqualTo(AuthService.hashToken(response.refreshToken()))
        .isNotEqualTo(response.refreshToken());

    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    verify(userRepository).save(userCaptor.capture());
    assertThat(userCaptor.getValue().isOnboardingComplete()).isTrue();
  }

  @Test
  void registerWithoutRoleLeavesOnboardingIncomplete() {
    RegisterRequest request =
        new RegisterRequest("Ana", "García", "ana@easycare.com", "password123", null);
    when(userRepository.existsByEmail("ana@easycare.com")).thenReturn(false);
    when(passwordEncoder.encode("password123")).thenReturn("hashed-pw");
    when(userRepository.save(any(User.class)))
        .thenAnswer(
            inv -> {
              User u = inv.getArgument(0);
              u.setId(UUID.randomUUID());
              return u;
            });
    when(jwtService.generateToken(any(UserPrincipal.class))).thenReturn("jwt-access-new");

    AuthResponse response = authService.register(request);

    assertThat(response.role()).isNull();
    assertThat(response.onboardingComplete()).isFalse();

    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    verify(userRepository).save(userCaptor.capture());
    assertThat(userCaptor.getValue().getRole()).isNull();
    assertThat(userCaptor.getValue().isOnboardingComplete()).isFalse();
  }

  @Test
  void loginRevokesPreviousActiveRefreshTokensAndIssuesNewPair() {
    User user = sampleUser();
    UserPrincipal principal = new UserPrincipal(user);
    when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
        .thenReturn(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    when(jwtService.generateToken(any(UserPrincipal.class))).thenReturn("jwt-login-1");

    AuthResponse response =
        authService.login(new LoginRequest("carlos@easycare.com", "password123"));

    verify(refreshTokenRepository).revokeAllActiveByUserId(eq(user.getId()), any());
    assertThat(response.accessToken()).isEqualTo("jwt-login-1");
    assertThat(response.refreshToken()).isNotBlank();
  }

  @Test
  void loginWithGoogleCreatesNewUserWithoutRoleAndOnboardingIncomplete() {
    when(googleTokenVerifier.verify("valid-id-token"))
        .thenReturn(
            new GoogleIdTokenPayload("google-sub-1", "ana@gmail.com", true, "Ana", "García"));
    when(userRepository.findByGoogleSub("google-sub-1")).thenReturn(Optional.empty());
    when(userRepository.findByEmail("ana@gmail.com")).thenReturn(Optional.empty());
    when(userRepository.save(any(User.class)))
        .thenAnswer(
            inv -> {
              User u = inv.getArgument(0);
              u.setId(UUID.randomUUID());
              return u;
            });
    when(jwtService.generateToken(any(UserPrincipal.class))).thenReturn("jwt-google-new");

    AuthResponse response = authService.loginWithGoogle("valid-id-token");

    assertThat(response.accessToken()).isEqualTo("jwt-google-new");
    assertThat(response.role()).isNull();
    assertThat(response.onboardingComplete()).isFalse();
    assertThat(response.email()).isEqualTo("ana@gmail.com");

    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    verify(userRepository).save(userCaptor.capture());
    User created = userCaptor.getValue();
    assertThat(created.getGoogleSub()).isEqualTo("google-sub-1");
    assertThat(created.getPasswordHash()).isNull();
    assertThat(created.getRole()).isNull();
    assertThat(created.isOnboardingComplete()).isFalse();
  }

  @Test
  void loginWithGoogleLinksExistingPasswordAccount() {
    User existing = sampleUser();
    existing.setGoogleSub(null);
    when(googleTokenVerifier.verify("valid-id-token"))
        .thenReturn(
            new GoogleIdTokenPayload(
                "google-sub-2", "carlos@easycare.com", true, "Carlos", "Martínez"));
    when(userRepository.findByGoogleSub("google-sub-2")).thenReturn(Optional.empty());
    when(userRepository.findByEmail("carlos@easycare.com")).thenReturn(Optional.of(existing));
    when(userRepository.save(existing)).thenReturn(existing);
    when(jwtService.generateToken(any(UserPrincipal.class))).thenReturn("jwt-google-link");

    AuthResponse response = authService.loginWithGoogle("valid-id-token");

    assertThat(existing.getGoogleSub()).isEqualTo("google-sub-2");
    assertThat(response.onboardingComplete()).isTrue();
    assertThat(response.role()).isEqualTo(Role.CAREGIVER);
    assertThat(response.accessToken()).isEqualTo("jwt-google-link");
    verify(userRepository).save(existing);
  }

  @Test
  void loginWithGoogleRejectsUnverifiedEmail() {
    when(googleTokenVerifier.verify("token"))
        .thenReturn(new GoogleIdTokenPayload("sub", "x@gmail.com", false, "X", "Y"));

    assertThatThrownBy(() -> authService.loginWithGoogle("token"))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);

    verify(userRepository, never()).save(any());
  }

  @Test
  void loginWithGoogleRejectsEmailLinkedToDifferentGoogleSub() {
    User existing = sampleUser();
    existing.setGoogleSub("other-sub");
    when(googleTokenVerifier.verify("token"))
        .thenReturn(
            new GoogleIdTokenPayload("new-sub", "carlos@easycare.com", true, "Carlos", "Martínez"));
    when(userRepository.findByGoogleSub("new-sub")).thenReturn(Optional.empty());
    when(userRepository.findByEmail("carlos@easycare.com")).thenReturn(Optional.of(existing));

    assertThatThrownBy(() -> authService.loginWithGoogle("token"))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void refreshRotatesTokenAndRevokesPreviousOne() {
    User user = sampleUser();
    String rawOldToken = "old-refresh-token";
    RefreshToken stored =
        RefreshToken.builder()
            .id(UUID.randomUUID())
            .tokenHash(AuthService.hashToken(rawOldToken))
            .user(user)
            .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusDays(1))
            .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(29))
            .build();

    when(refreshTokenRepository.findByTokenHash(AuthService.hashToken(rawOldToken)))
        .thenReturn(Optional.of(stored));
    when(jwtService.generateToken(any(UserPrincipal.class))).thenReturn("jwt-access-2");

    AuthResponse rotated = authService.refresh(new RefreshTokenRequest(rawOldToken));

    assertThat(stored.getRevokedAt()).isNotNull();
    assertThat(stored.getReplacedByTokenHash())
        .isEqualTo(AuthService.hashToken(rotated.refreshToken()));
    assertThat(rotated.accessToken()).isEqualTo("jwt-access-2");
    assertThat(rotated.refreshToken()).isNotBlank().isNotEqualTo(rawOldToken);
  }

  @Test
  void refreshWithinGracePeriodIssuesNewTokenPairAndRevokesLostChildWithoutRevokingAllSessions() {
    User user = sampleUser();
    String rawRetriedToken = "retried-refresh-token";
    String lostChildHash = AuthService.hashToken("lost-child-refresh-token");

    RefreshToken storedParent =
        RefreshToken.builder()
            .id(UUID.randomUUID())
            .tokenHash(AuthService.hashToken(rawRetriedToken))
            .user(user)
            .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusHours(1))
            .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(29))
            .revokedAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(15))
            .replacedByTokenHash(lostChildHash)
            .build();

    RefreshToken lostChild =
        RefreshToken.builder()
            .id(UUID.randomUUID())
            .tokenHash(lostChildHash)
            .user(user)
            .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(15))
            .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(30))
            .build();

    when(refreshTokenRepository.findByTokenHash(AuthService.hashToken(rawRetriedToken)))
        .thenReturn(Optional.of(storedParent));
    when(refreshTokenRepository.findByTokenHash(lostChildHash)).thenReturn(Optional.of(lostChild));
    when(jwtService.generateToken(any(UserPrincipal.class))).thenReturn("jwt-access-grace");

    AuthResponse response = authService.refresh(new RefreshTokenRequest(rawRetriedToken));

    assertThat(response.accessToken()).isEqualTo("jwt-access-grace");
    assertThat(response.refreshToken()).isNotBlank().isNotEqualTo(rawRetriedToken);
    assertThat(lostChild.getRevokedAt()).isNotNull();
    assertThat(storedParent.getReplacedByTokenHash())
        .isEqualTo(AuthService.hashToken(response.refreshToken()))
        .isNotEqualTo(lostChildHash);
    verify(refreshTokenRepository, never()).revokeAllActiveByUserId(any(), any());
  }

  @Test
  void refreshOutsideGracePeriodRevokesAllUserTokensAndReturnsUnauthorized() {
    User user = sampleUser();
    String reusedRawToken = "reused-refresh-token";
    RefreshToken stored =
        RefreshToken.builder()
            .id(UUID.randomUUID())
            .tokenHash(AuthService.hashToken(reusedRawToken))
            .user(user)
            .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusHours(2))
            .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(20))
            .revokedAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(90))
            .replacedByTokenHash(AuthService.hashToken("child-token"))
            .build();

    when(refreshTokenRepository.findByTokenHash(AuthService.hashToken(reusedRawToken)))
        .thenReturn(Optional.of(stored));

    assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest(reusedRawToken)))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);

    verify(refreshTokenRepository).revokeAllActiveByUserId(eq(user.getId()), any());
  }

  @Test
  void refreshWithExplicitlyLoggedOutTokenWithinGraceWindowRevokesAllAndReturnsUnauthorized() {
    User user = sampleUser();
    String loggedOutRawToken = "logged-out-refresh-token";
    RefreshToken stored =
        RefreshToken.builder()
            .id(UUID.randomUUID())
            .tokenHash(AuthService.hashToken(loggedOutRawToken))
            .user(user)
            .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(10))
            .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(20))
            .revokedAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(5))
            .replacedByTokenHash(null)
            .build();

    when(refreshTokenRepository.findByTokenHash(AuthService.hashToken(loggedOutRawToken)))
        .thenReturn(Optional.of(stored));

    assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest(loggedOutRawToken)))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);

    verify(refreshTokenRepository).revokeAllActiveByUserId(eq(user.getId()), any());
  }

  @Test
  void refreshWithExpiredTokenReturnsUnauthorized() {
    User user = sampleUser();
    String expiredRawToken = "expired-refresh-token";
    RefreshToken stored =
        RefreshToken.builder()
            .id(UUID.randomUUID())
            .tokenHash(AuthService.hashToken(expiredRawToken))
            .user(user)
            .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusDays(31))
            .expiresAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1))
            .build();

    when(refreshTokenRepository.findByTokenHash(AuthService.hashToken(expiredRawToken)))
        .thenReturn(Optional.of(stored));

    assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest(expiredRawToken)))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);

    assertThat(stored.getRevokedAt()).isNotNull();
  }

  @Test
  void logoutRevokesStoredRefreshToken() {
    User user = sampleUser();
    String rawToken = "active-refresh-token";
    RefreshToken stored =
        RefreshToken.builder()
            .id(UUID.randomUUID())
            .tokenHash(AuthService.hashToken(rawToken))
            .user(user)
            .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusHours(1))
            .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(10))
            .build();

    when(refreshTokenRepository.findByTokenHash(AuthService.hashToken(rawToken)))
        .thenReturn(Optional.of(stored));

    authService.logout(new LogoutRequest(rawToken));

    assertThat(stored.getRevokedAt()).isNotNull();
    verify(refreshTokenRepository).save(stored);
  }

  private User sampleUser() {
    User user =
        User.builder()
            .firstName("Carlos")
            .lastName("Martínez")
            .email("carlos@easycare.com")
            .passwordHash("hashed")
            .role(Role.CAREGIVER)
            .onboardingComplete(true)
            .build();
    user.setId(UUID.randomUUID());
    return user;
  }
}
