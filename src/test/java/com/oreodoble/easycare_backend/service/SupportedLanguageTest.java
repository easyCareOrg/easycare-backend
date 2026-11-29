package com.oreodoble.easycare_backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SupportedLanguageTest {

  @Test
  void parsesSimpleAndWeightedAcceptLanguageHeaders() {
    assertThat(SupportedLanguage.fromAcceptLanguage("es")).isEqualTo(SupportedLanguage.ES);
    assertThat(SupportedLanguage.fromAcceptLanguage("ca-ES")).isEqualTo(SupportedLanguage.CA);
    assertThat(SupportedLanguage.fromAcceptLanguage("en-US,en;q=0.9,es;q=0.8"))
        .isEqualTo(SupportedLanguage.EN);
    assertThat(SupportedLanguage.fromAcceptLanguage("fr-FR;q=0.9,ca;q=0.8,es;q=0.5"))
        .isEqualTo(SupportedLanguage.CA);
    assertThat(SupportedLanguage.fromAcceptLanguage("fr-FR")).isNull();
    assertThat(SupportedLanguage.fromAcceptLanguage("")).isNull();
    assertThat(SupportedLanguage.fromAcceptLanguage(null)).isNull();
  }
}
