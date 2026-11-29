package com.oreodoble.easycare_backend.service;

import java.util.List;
import java.util.Locale;

public enum SupportedLanguage {
  ES("es", "español"),
  CA("ca", "català"),
  EN("en", "English");

  private final String code;
  private final String promptName;

  SupportedLanguage(String code, String promptName) {
    this.code = code;
    this.promptName = promptName;
  }

  public String code() {
    return code;
  }

  public String promptName() {
    return promptName;
  }

  /**
   * Parses an HTTP {@code Accept-Language} header (or simple language code such as {@code "ca"},
   * {@code "en-US"}, {@code "es-ES,es;q=0.9"}) into a supported language, or {@code null} if
   * missing or unsupported.
   */
  public static SupportedLanguage fromAcceptLanguage(String acceptLanguage) {
    if (acceptLanguage == null || acceptLanguage.isBlank()) {
      return null;
    }
    try {
      List<Locale.LanguageRange> ranges = Locale.LanguageRange.parse(acceptLanguage);
      for (Locale.LanguageRange range : ranges) {
        SupportedLanguage matched = matchTag(range.getRange());
        if (matched != null) {
          return matched;
        }
      }
    } catch (IllegalArgumentException ignored) {
      for (String token : acceptLanguage.split(",")) {
        SupportedLanguage matched = matchTag(token.split(";")[0]);
        if (matched != null) {
          return matched;
        }
      }
    }
    return null;
  }

  private static SupportedLanguage matchTag(String rawTag) {
    if (rawTag == null || rawTag.isBlank()) {
      return null;
    }
    String primary = rawTag.trim().toLowerCase(Locale.ROOT).split("[-_]")[0];
    return switch (primary) {
      case "es" -> ES;
      case "ca" -> CA;
      case "en" -> EN;
      default -> null;
    };
  }
}
