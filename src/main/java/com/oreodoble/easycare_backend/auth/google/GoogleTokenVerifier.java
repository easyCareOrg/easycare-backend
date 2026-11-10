package com.oreodoble.easycare_backend.auth.google;

/** Verifies Google ID tokens and returns payload claims. */
public interface GoogleTokenVerifier {

  /**
   * @throws org.springframework.web.server.ResponseStatusException if the token is invalid
   */
  GoogleIdTokenPayload verify(String idToken);
}
