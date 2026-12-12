package com.ridebokking.config;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Testing environment only: starts a real PostgreSQL server (binaries come from Maven) so the
 * project runs on a PC without installing PostgreSQL. Production sets rb.db.embedded=false and
 * uses spring.datasource.* (RB_DB_URL) instead.
 *
 * The cluster folder is kept between runs (creating it takes a long time on Windows).
 * With rb.db.embedded-fresh-database=true (automated tests) the database is dropped and created
 * again at start, so every test run begins empty.
 */
@Configuration
@ConditionalOnProperty(prefix = "rb.db", name = "embedded", havingValue = "true")
public class EmbeddedDatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedDatabaseConfig.class);

    @Bean(destroyMethod = "close")
    public EmbeddedPostgres embeddedPostgres(AppProperties props) throws IOException {
        AppProperties.Db db = props.db();
        EmbeddedPostgres.Builder builder = EmbeddedPostgres.builder();
        if (db.embeddedPort() > 0) {
            builder.setPort(db.embeddedPort());
        }
        if (db.embeddedDataDir() != null && !db.embeddedDataDir().isBlank()) {
            File dir = new File(db.embeddedDataDir()).getAbsoluteFile();
            dir.mkdirs();
            copyTemplateIfEmpty(dir, db.embeddedTemplateDir());
            builder.setDataDirectory(dir).setCleanDataDirectory(db.embeddedClean());
        }
        // A busy or slow PC can need much longer than the library's 10 s default to start PostgreSQL.
        builder.setPGStartupWait(java.time.Duration.ofSeconds(Long.getLong("rb.db.embedded-start-wait-seconds", 120)));
        EmbeddedPostgres pg = builder.start();
        log.info("Embedded PostgreSQL (testing only) started on port {}", pg.getPort());
        return pg;
    }

    /**
     * Creating a new PostgreSQL cluster (initdb) is slow and sometimes fails on the development PC
     * (security software removes files while they are created). If a known-good cluster folder is
     * configured, it is copied instead. The copy is a normal cluster; databases inside are dropped
     * and created again by the app when needed.
     */
    private static void copyTemplateIfEmpty(File dir, String templateDir) throws IOException {
        if (templateDir == null || templateDir.isBlank() || new File(dir, "PG_VERSION").exists()) return;
        Path src = Path.of(templateDir).toAbsolutePath();
        if (!Files.exists(src.resolve("PG_VERSION"))) return;
        if (Files.exists(src.resolve("postmaster.pid"))) {
            log.warn("Template cluster {} seems to be running; not copying it", src);
            return;
        }
        Path dst = dir.toPath();
        try (var walk = Files.walk(src)) {
            for (Path p : (Iterable<Path>) walk::iterator) {
                Path target = dst.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        log.info("Embedded PostgreSQL: copied template cluster {} to {}", src, dst);
    }

    @Bean
    @Primary
    public DataSource dataSource(EmbeddedPostgres pg, AppProperties props) throws SQLException {
        String name = props.db().embeddedDatabase();
        if (name == null || name.isBlank() || "postgres".equals(name)) {
            return pg.getPostgresDatabase();
        }
        if (!name.matches("[a-z_][a-z0-9_]{0,40}")) throw new IllegalArgumentException("Bad database name " + name);
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            if (props.db().embeddedFreshDatabase()) {
                s.execute("DROP DATABASE IF EXISTS " + name + " WITH (FORCE)");
            }
            var rs = s.executeQuery("SELECT 1 FROM pg_database WHERE datname = '" + name + "'");
            if (!rs.next()) s.execute("CREATE DATABASE " + name + " ENCODING 'UTF8'");
        }
        return pg.getDatabase("postgres", name);
    }
}
