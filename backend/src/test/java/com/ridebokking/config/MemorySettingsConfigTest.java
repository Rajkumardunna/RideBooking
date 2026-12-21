package com.ridebokking.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * The hosted DEV backend runs on a 512 MB Render instance. Heap at 75% of RAM plus ~230 MB of class/code/thread
 * memory went over the limit and Render restarted the service. These checks keep the small-instance settings.
 */
class MemorySettingsConfigTest {

    private static String devProperty(Map<String, Object> envVars, String key) throws IOException {
        List<PropertySource<?>> docs = new YamlPropertySourceLoader()
                .load("application-dev.yml", new ClassPathResource("application-dev.yml"));
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        env.getPropertySources().addFirst(new MapPropertySource("fakeEnv", envVars));
        env.getPropertySources().addLast(docs.get(0));
        return env.getProperty(key);
    }

    @Test
    void devProfileUsesSmallPoolsByDefault() throws IOException {
        assertEquals("5", devProperty(Map.of(), "spring.datasource.hikari.maximum-pool-size"));
        assertEquals("2", devProperty(Map.of(), "spring.datasource.hikari.minimum-idle"));
        assertEquals("40", devProperty(Map.of(), "server.tomcat.threads.max"));
        assertEquals("256", devProperty(Map.of(), "spring.jpa.properties.hibernate.query.plan_cache_max_size"));
    }

    @Test
    void devPoolsCanBeRaisedFromTheEnvironment() throws IOException {
        Map<String, Object> env = Map.of("RB_DB_POOL_SIZE", "10", "RB_TOMCAT_MAX_THREADS", "100");
        assertEquals("10", devProperty(env, "spring.datasource.hikari.maximum-pool-size"));
        assertEquals("100", devProperty(env, "server.tomcat.threads.max"));
    }

    private static String dockerfile() throws IOException {
        // Tests run from backend/; the Dockerfile lives in infrastructure/ at the project root.
        for (Path p : List.of(Path.of("../infrastructure/Dockerfile.backend"), Path.of("infrastructure/Dockerfile.backend"))) {
            if (Files.exists(p)) return Files.readString(p);
        }
        throw new AssertionError("infrastructure/Dockerfile.backend not found");
    }

    @Test
    void dockerImageKeepsHeapSmallAndLetsTheHostOverrideJavaOpts() throws IOException {
        String file = dockerfile();
        Matcher opts = Pattern.compile("ENV JAVA_OPTS=\"([^\"]*)\"").matcher(file);
        assertTrue(opts.find(), "Dockerfile must set default JAVA_OPTS");
        Matcher pct = Pattern.compile("-XX:MaxRAMPercentage=(\\d+)").matcher(opts.group(1));
        assertTrue(pct.find(), "JAVA_OPTS must cap the heap with MaxRAMPercentage");
        int percent = Integer.parseInt(pct.group(1));
        assertTrue(percent <= 45, "heap above 45% of 512 MB leaves too little room outside the heap: " + percent);
        assertTrue(opts.group(1).contains("-XX:MaxMetaspaceSize="), "metaspace must be capped");
        assertTrue(opts.group(1).contains("-XX:+ExitOnOutOfMemoryError"), "a broken JVM must exit so the host restarts it");
        assertTrue(file.contains("ENTRYPOINT [\"sh\", \"-c\", \"exec java $JAVA_OPTS -jar app.jar\"]"),
                "the entrypoint must read JAVA_OPTS and exec java (PID 1)");
        assertFalse(file.contains("-XX:MaxRAMPercentage=75"), "the old 75% heap does not fit 512 MB");
    }
}
