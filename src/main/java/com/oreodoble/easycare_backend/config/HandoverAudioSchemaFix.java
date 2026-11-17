package com.oreodoble.easycare_backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate ddl-auto=update does not refresh Postgres CHECK constraints when new enum values are
 * added. {@code EXTRACTING} was added later and older DBs reject it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class HandoverAudioSchemaFix implements ApplicationRunner {

  private final JdbcTemplate jdbcTemplate;

  @Override
  public void run(ApplicationArguments args) {
    String constraintDef =
        jdbcTemplate.query(
            """
            SELECT pg_get_constraintdef(c.oid)
            FROM pg_constraint c
            JOIN pg_class t ON t.oid = c.conrelid
            WHERE t.relname = 'handover_audios'
              AND c.conname = 'handover_audios_processing_status_check'
            """,
            rs -> rs.next() ? rs.getString(1) : null);

    if (constraintDef == null || constraintDef.contains("EXTRACTING")) {
      return;
    }

    jdbcTemplate.execute(
        "ALTER TABLE handover_audios DROP CONSTRAINT handover_audios_processing_status_check");
    jdbcTemplate.execute(
        """
        ALTER TABLE handover_audios
          ADD CONSTRAINT handover_audios_processing_status_check
          CHECK (processing_status::text = ANY (ARRAY[
            'PENDING','UPLOADING','UPLOADED','PROCESSING','EXTRACTING','COMPLETED','ERROR'
          ]::text[]))
        """);
    log.info("Updated handover_audios_processing_status_check to include EXTRACTING");
  }
}
