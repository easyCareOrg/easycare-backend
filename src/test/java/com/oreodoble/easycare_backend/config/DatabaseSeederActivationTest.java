package com.oreodoble.easycare_backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;

class DatabaseSeederActivationTest {

  @Test
  void requiresExplicitPropertyAndDoesNotMatchIfMissing() {
    ConditionalOnProperty condition =
        DatabaseSeeder.class.getAnnotation(ConditionalOnProperty.class);

    assertThat(condition).isNotNull();
    assertThat(condition.name()).containsExactly("easycare.seed.enabled");
    assertThat(condition.havingValue()).isEqualTo("true");
    assertThat(condition.matchIfMissing()).isFalse();
  }

  @Test
  void skipsExecutionWhenDatasourceIsNotLoopbackPostgres() {
    EntityManager entityManager = mock(EntityManager.class);
    PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    ObjectMapper objectMapper = new ObjectMapper();
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty(
                "spring.datasource.url", "jdbc:postgresql://prod-db.example.com:5432/easycare_db");

    DatabaseSeeder seeder =
        new DatabaseSeeder(entityManager, passwordEncoder, objectMapper, environment);
    seeder.run();

    verifyNoInteractions(entityManager, passwordEncoder);
  }
}
