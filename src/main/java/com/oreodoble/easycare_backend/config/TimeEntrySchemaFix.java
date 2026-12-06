package com.oreodoble.easycare_backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Garantiza en PostgreSQL el índice único parcial que impide dos fichajes en curso ({@code OPEN})
 * simultáneos para un mismo cuidador, incluso entre círculos distintos.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TimeEntrySchemaFix implements ApplicationRunner {

  private final JdbcTemplate jdbcTemplate;

  @Override
  public void run(ApplicationArguments args) {
    String tableExists =
        jdbcTemplate.queryForObject("SELECT to_regclass('time_entries')::text", String.class);
    if (tableExists == null) {
      return;
    }

    jdbcTemplate.execute(
        """
        CREATE UNIQUE INDEX IF NOT EXISTS uq_time_entries_open_per_caregiver
        ON time_entries (caregiver_id)
        WHERE status = 'OPEN' AND clock_out_at IS NULL AND deleted_at IS NULL
        """);
    log.debug("Verified partial unique index uq_time_entries_open_per_caregiver on time_entries");
  }
}
