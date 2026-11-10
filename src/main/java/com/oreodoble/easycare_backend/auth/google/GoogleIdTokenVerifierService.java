package com.oreodoble.easycare_backend.auth.google;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GoogleIdTokenVerifierService implements GoogleTokenVerifier {

  private final List<String> clientIds;
  private final GoogleIdTokenVerifier verifier;

  public GoogleIdTokenVerifierService(@Value("${app.google.client-ids:}") String clientIdsCsv) {
    this.clientIds =
        Arrays.stream(clientIdsCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    this.verifier =
        new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
            .setAudience(clientIds)
            .build();
  }

  @Override
  public GoogleIdTokenPayload verify(String idToken) {
    if (clientIds.isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE,
          "Login con Google no configurado (app.google.client-ids / GOOGLE_CLIENT_IDS)");
    }
    if (idToken == null || idToken.isBlank()) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token de Google requerido");
    }

    GoogleIdToken token;
    try {
      token = verifier.verify(idToken.trim());
    } catch (GeneralSecurityException | IOException e) {
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "No se pudo verificar el token de Google", e);
    }

    if (token == null) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token de Google no válido");
    }

    GoogleIdToken.Payload payload = token.getPayload();
    String email = payload.getEmail();
    if (email == null || email.isBlank()) {
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "El token de Google no incluye email");
    }

    String givenName = stringClaim(payload, "given_name");
    String familyName = stringClaim(payload, "family_name");

    return new GoogleIdTokenPayload(
        payload.getSubject(),
        email,
        Boolean.TRUE.equals(payload.getEmailVerified()),
        givenName,
        familyName);
  }

  private static String stringClaim(GoogleIdToken.Payload payload, String key) {
    Object value = payload.get(key);
    return value instanceof String s ? s : null;
  }
}
