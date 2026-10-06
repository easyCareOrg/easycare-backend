package com.oreodoble.kedeia_backend.auth;

import com.oreodoble.kedeia_backend.auth.dto.AuthResponse;
import com.oreodoble.kedeia_backend.auth.dto.LoginRequest;
import com.oreodoble.kedeia_backend.auth.dto.RegisterRequest;
import com.oreodoble.kedeia_backend.model.User;
import com.oreodoble.kedeia_backend.repository.UserRepository;
import com.oreodoble.kedeia_backend.security.JwtService;
import com.oreodoble.kedeia_backend.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AuthService {

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final AuthenticationManager authenticationManager;

  public AuthResponse register(RegisterRequest request) {
    if (userRepository.existsByEmail(request.email())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "El email ya está registrado");
    }

    User user =
        User.builder()
            .firstName(request.firstName())
            .lastName(request.lastName())
            .email(request.email().toLowerCase().trim())
            .passwordHash(passwordEncoder.encode(request.password()))
            .role(request.role())
            .build();

    User saved = userRepository.save(user);
    UserPrincipal principal = new UserPrincipal(saved);
    String token = jwtService.generateToken(principal);

    return AuthResponse.of(
        token,
        saved.getId(),
        saved.getEmail(),
        saved.getFirstName(),
        saved.getLastName(),
        saved.getRole());
  }

  public AuthResponse login(LoginRequest request) {
    Authentication authentication =
        authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(
                request.email().toLowerCase().trim(), request.password()));

    UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
    String token = jwtService.generateToken(principal);

    return AuthResponse.of(
        token,
        principal.getId(),
        principal.getEmail(),
        principal.getFirstName(),
        principal.getLastName(),
        principal.getRole());
  }
}
