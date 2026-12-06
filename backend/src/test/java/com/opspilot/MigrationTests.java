package com.opspilot;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class MigrationTests {
    @Test
    void upgradesVersionOneWithoutLosingExistingService() {
        // An isolated H2 schema tests the upgrade path. Oracle CI separately runs
        // the actual Oracle engine against the same migration resources.
        String url = "jdbc:h2:mem:upgrade-" + UUID.randomUUID() + ";MODE=Oracle;DB_CLOSE_DELAY=-1";
        var first = Flyway.configure().dataSource(url, "sa", "").target("1").load();
        first.migrate();
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(url, "sa", ""));
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO monitored_services(id, name, created_at) VALUES (?, 'Existing service', CURRENT_TIMESTAMP)", id);
        var latest = Flyway.configure().dataSource(url, "sa", "").load();
        assertThat(latest.migrate().migrationsExecuted).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT name FROM monitored_services WHERE id = ?", String.class, id))
            .isEqualTo("Existing service");
        latest.validate();
        assertThat(latest.migrate().migrationsExecuted).isZero();
    }
}
