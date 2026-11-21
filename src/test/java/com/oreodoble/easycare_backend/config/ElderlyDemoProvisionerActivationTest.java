package com.oreodoble.easycare_backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

class ElderlyDemoProvisionerActivationTest {

  @Test
  void requiresExplicitPropertyAndDoesNotMatchIfMissing() {
    ConditionalOnProperty condition =
        ElderlyDemoProvisioner.class.getAnnotation(ConditionalOnProperty.class);

    assertThat(condition).isNotNull();
    assertThat(condition.name()).containsExactly("easycare.development.elderly-demo");
    assertThat(condition.havingValue()).isEqualTo("true");
    assertThat(condition.matchIfMissing()).isFalse();
  }
}
