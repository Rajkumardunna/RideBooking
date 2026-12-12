package com.ridebokking;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Tests only. When the tests use an external PostgreSQL (CI or a local server, rb.db.embedded=false)
 * instead of the embedded one, -Drb.test.clean-db=true empties the test database before the migrations,
 * so every run starts from a clean schema like the embedded "fresh database" does.
 * Needs -Dspring.flyway.clean-disabled=false. Never present in the application jar.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "rb.test.clean-db", havingValue = "true")
class TestDatabaseCleanConfig {

    @Bean
    FlywayMigrationStrategy cleanThenMigrate() {
        return flyway -> {
            flyway.clean();
            flyway.migrate();
        };
    }
}
