package com.oreodoble.easycare_backend.config;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Strict loopback check for local-only development runners. Accepts only a single PostgreSQL JDBC
 * host that is exactly {@code localhost}, {@code 127.0.0.1}, {@code ::1}, or {@code [::1]} (JDK 21
 * {@link URI#getHost()} form), with an optional numeric port in 1..65535. Rejects multi-host lists,
 * userinfo, empty/implicit host, and query parameters that can redirect the connection.
 */
public final class LocalPostgresDatasource {

  private static final String JDBC_POSTGRES_PREFIX = "jdbc:postgresql://";

  private static final Set<String> DESTINATION_QUERY_KEYS =
      Set.of("host", "hostaddr", "pghost", "pghostaddr", "service");

  private LocalPostgresDatasource() {}

  public static boolean isLoopbackUrl(String jdbcUrl) {
    if (jdbcUrl == null || jdbcUrl.isBlank()) {
      return false;
    }
    String trimmed = jdbcUrl.trim();
    if (!trimmed.regionMatches(true, 0, JDBC_POSTGRES_PREFIX, 0, JDBC_POSTGRES_PREFIX.length())) {
      return false;
    }

    URI uri;
    try {
      // Strip only the "jdbc:" prefix so URI can parse postgresql://authority/path?query
      uri = URI.create(trimmed.substring("jdbc:".length()));
    } catch (IllegalArgumentException ex) {
      return false;
    }

    if (!"postgresql".equalsIgnoreCase(uri.getScheme())) {
      return false;
    }
    if (uri.getUserInfo() != null) {
      return false;
    }

    String authority = uri.getRawAuthority();
    if (authority == null || authority.isBlank()) {
      return false;
    }
    // Multi-host JDBC URLs use commas in the authority (e.g. host1:1,host2:2).
    if (authority.indexOf(',') >= 0) {
      return false;
    }

    String host = uri.getHost();
    if (host == null || host.isBlank()) {
      return false;
    }

    // getPort() is -1 when omitted (default Postgres port); otherwise require 1..65535.
    int port = uri.getPort();
    if (port != -1 && (port < 1 || port > 65535)) {
      return false;
    }

    if (!isLoopbackHost(host)) {
      return false;
    }

    return !redirectsDestination(uri.getRawQuery());
  }

  private static boolean isLoopbackHost(String host) {
    // JDK 21 URI.getHost() keeps brackets for IPv6 literals (e.g. "[::1]").
    return "localhost".equalsIgnoreCase(host)
        || "127.0.0.1".equals(host)
        || "::1".equals(host)
        || "[::1]".equals(host);
  }

  private static boolean redirectsDestination(String rawQuery) {
    if (rawQuery == null || rawQuery.isBlank()) {
      return false;
    }
    for (String pair : rawQuery.split("&")) {
      if (pair.isEmpty()) {
        continue;
      }
      int eq = pair.indexOf('=');
      String key = (eq >= 0 ? pair.substring(0, eq) : pair).trim().toLowerCase(Locale.ROOT);
      if (DESTINATION_QUERY_KEYS.contains(key)) {
        return true;
      }
    }
    return false;
  }
}
