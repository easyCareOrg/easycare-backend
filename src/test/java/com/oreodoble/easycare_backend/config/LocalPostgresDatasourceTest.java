package com.oreodoble.easycare_backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LocalPostgresDatasourceTest {

  @ParameterizedTest
  @ValueSource(
      strings = {
        "jdbc:postgresql://localhost:5440/easycare_db",
        "jdbc:postgresql://LOCALHOST:5440/easycare_db",
        "jdbc:postgresql://127.0.0.1:5440/easycare_db",
        "jdbc:postgresql://[::1]:5440/easycare_db",
        "jdbc:postgresql://[::1]:5542/test",
        "jdbc:postgresql://localhost/easycare_db",
        "jdbc:postgresql://127.0.0.1/easycare_db?sslmode=disable",
        "jdbc:postgresql://localhost:5542/easycare_db?currentSchema=public"
      })
  void acceptsStrictLoopbackHosts(String url) {
    assertThat(LocalPostgresDatasource.isLoopbackUrl(url)).isTrue();
  }

  @Test
  void acceptsJdk21BracketedIpv6LoopbackHost() {
    // Mirrors URI.create("postgresql://[::1]:5542/test").getHost() on JDK 21 → "[::1]"
    assertThat(LocalPostgresDatasource.isLoopbackUrl("jdbc:postgresql://[::1]:5542/test")).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "jdbc:postgresql://localhost:5440,db.example:5432/easycare_db",
        "jdbc:postgresql://127.0.0.1:5432,localhost:5440/db",
        "jdbc:postgresql://user@localhost:5440/easycare_db",
        "jdbc:postgresql://user:secret@127.0.0.1:5440/easycare_db",
        "jdbc:postgresql:///easycare_db",
        "jdbc:postgresql://localhost.evil.com:5440/easycare_db",
        "jdbc:postgresql://127.0.0.1.attacker.com:5440/db",
        "jdbc:postgresql://my-localhost.example.com:5432/db",
        "jdbc:postgresql://192.168.1.10:5432/db",
        "jdbc:postgresql://db.easycare.test:5432/db",
        "jdbc:mysql://localhost:3306/db",
        "jdbc:postgresql://[::2]:5440/db",
        "jdbc:postgresql://[::1]evil:5440/db",
        "jdbc:postgresql://[::1]:5440extra/db",
        "jdbc:postgresql://localhost:abc/easycare_db",
        "jdbc:postgresql://localhost:5440/easycare_db?host=db.example.com",
        "jdbc:postgresql://localhost:5440/easycare_db?hostaddr=8.8.8.8",
        "jdbc:postgresql://localhost:5440/easycare_db?PGHOST=remote.example",
        "jdbc:postgresql://localhost:5440/easycare_db?service=prod",
        "not-a-jdbc-url"
      })
  void rejectsNonLoopbackOrUnsafeUrls(String url) {
    assertThat(LocalPostgresDatasource.isLoopbackUrl(url)).isFalse();
  }

  @Test
  void rejectsNullAndBlank() {
    assertThat(LocalPostgresDatasource.isLoopbackUrl(null)).isFalse();
    assertThat(LocalPostgresDatasource.isLoopbackUrl("")).isFalse();
    assertThat(LocalPostgresDatasource.isLoopbackUrl("   ")).isFalse();
  }

  @Test
  void reasonableParamsDoNotChangeAcceptedLoopbackHost() {
    assertThat(
            LocalPostgresDatasource.isLoopbackUrl(
                "jdbc:postgresql://localhost:5440/easycare_db?sslmode=disable&ApplicationName=demo"))
        .isTrue();
  }
}
