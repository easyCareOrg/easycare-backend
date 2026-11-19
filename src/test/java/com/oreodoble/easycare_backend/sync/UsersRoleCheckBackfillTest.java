package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class UsersRoleCheckBackfillTest {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private SyncBackfill syncBackfill;

  @Test
  void widensLegacyUsersRoleCheckToIncludeElderly() {
    jdbc.execute("ALTER TABLE users DROP CONSTRAINT IF EXISTS users_role_check");
    jdbc.execute(
        "ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IS NULL OR role IN ('FAMILY_COORDINATOR','CAREGIVER'))");

    syncBackfill.run(new DefaultApplicationArguments());

    assertThatCode(() -> jdbc.update("UPDATE users SET role = 'ELDERLY' WHERE false"))
        .doesNotThrowAnyException();

    Integer allowsElderly =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM pg_constraint
            WHERE conname = 'users_role_check'
              AND pg_get_constraintdef(oid) LIKE '%ELDERLY%'
            """,
            Integer.class);
    assertThat(allowsElderly).isEqualTo(1);
  }
}
