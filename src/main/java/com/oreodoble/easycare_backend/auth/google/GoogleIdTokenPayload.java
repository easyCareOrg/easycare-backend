package com.oreodoble.easycare_backend.auth.google;

/** Verified claims extracted from a Google ID token. */
public record GoogleIdTokenPayload(
    String subject, String email, boolean emailVerified, String givenName, String familyName) {}
