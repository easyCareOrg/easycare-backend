package com.oreodoble.easycare_backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * ddl-auto=update adds columns but often keeps old NOT NULL constraints. Google-only users need
 * nullable {@code password_hash} and {@code role}. Also backfill onboarding for legacy rows.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class UserAuthSchemaFix implements ApplicationRunner {

  private final JdbcTemplate jdbcTemplate;

  @Override
  public void run(ApplicationArguments args) {
    dropNotNullIfPresent("password_hash");
    dropNotNullIfPresent("role");

    int updated =
        jdbcTemplate.update(
            "UPDATE users SET onboarding_complete = TRUE WHERE onboarding_complete IS NULL");
    if (updated > 0) {
      log.info("Backfilled onboarding_complete=true for {} existing user(s)", updated);
    }
  }

  private void dropNotNullIfPresent(String column) {
    Boolean isNullable =
        jdbcTemplate.query(
            """
            SELECT is_nullable = 'YES'
            FROM information_schema.columns
            WHERE table_schema = current_schema()
              AND table_name = 'users'
              AND column_name = ?
            """,
            rs -> rs.next() ? rs.getBoolean(1) : null,
            column);

    if (Boolean.FALSE.equals(isNullable)) {
      jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN " + column + " DROP NOT NULL");
      log.info("Dropped NOT NULL on users.{}", column);
    }
  }
}
