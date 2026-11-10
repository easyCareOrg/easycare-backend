package com.oreodoble.easycare_backend.auth;

import com.oreodoble.easycare_backend.auth.dto.AuthResponse;
import com.oreodoble.easycare_backend.auth.dto.GoogleAuthRequest;
import com.oreodoble.easycare_backend.auth.dto.LoginRequest;
import com.oreodoble.easycare_backend.auth.dto.LogoutRequest;
import com.oreodoble.easycare_backend.auth.dto.RefreshTokenRequest;
import com.oreodoble.easycare_backend.auth.dto.RegisterRequest;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Auth", description = "Registro, inicio de sesión y renovación con JWT")
public class AuthController {

  private final AuthService authService;

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Registrar un nuevo usuario")
  public ApiResponse<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
    return ApiResponse.created(authService.register(request));
  }

  @PostMapping("/login")
  @Operation(summary = "Iniciar sesión y obtener un JWT y refresh token")
  public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
    return ApiResponse.ok(authService.login(request));
  }

  @PostMapping("/google")
  @Operation(summary = "Iniciar sesión o registrarse con un ID token de Google")
  public ApiResponse<AuthResponse> google(@Valid @RequestBody GoogleAuthRequest request) {
    return ApiResponse.ok(authService.loginWithGoogle(request.idToken()));
  }

  @PostMapping("/refresh")
  @Operation(summary = "Renovar el access token y rotar el refresh token")
  public ApiResponse<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
    return ApiResponse.ok(authService.refresh(request));
  }

  @PostMapping("/logout")
  @Operation(summary = "Revocar el refresh token y cerrar sesión")
  public ApiResponse<Void> logout(@RequestBody(required = false) LogoutRequest request) {
    authService.logout(request);
    return ApiResponse.ok("Sesión cerrada", null);
  }
}
