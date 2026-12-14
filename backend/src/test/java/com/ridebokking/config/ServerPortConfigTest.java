package com.ridebokking.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * Hosted platforms (Render) give the port in PORT and route to 0.0.0.0. The port order is PORT, then RB_PORT,
 * then 8080; the DEV and production profiles bind to every interface.
 */
class ServerPortConfigTest {

    /** Resolves a property from the given yml document (0 = top section) with the given environment variables. */
    private static String resolve(String yml, int document, Map<String, Object> envVars, String key) throws IOException {
        List<PropertySource<?>> docs = new YamlPropertySourceLoader().load(yml, new ClassPathResource(yml));
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        env.getPropertySources().addFirst(new MapPropertySource("fakeEnv", envVars));
        env.getPropertySources().addLast(docs.get(document));
        return env.getProperty(key);
    }

    private static int productionDocument() throws IOException {
        List<PropertySource<?>> docs = new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"));
        for (int i = 0; i < docs.size(); i++) {
            if ("production".equals(String.valueOf(docs.get(i).getProperty("spring.config.activate.on-profile")))) return i;
        }
        throw new AssertionError("production section not found in application.yml");
    }

    @Test
    void renderPortWinsThenRbPortThenDefault() throws IOException {
        assertEquals("10000", resolve("application.yml", 0, Map.of("PORT", "10000", "RB_PORT", "9090"), "server.port"));
        assertEquals("10000", resolve("application.yml", 0, Map.of("PORT", "10000"), "server.port"));
        assertEquals("9090", resolve("application.yml", 0, Map.of("RB_PORT", "9090"), "server.port"));
        assertEquals("8080", resolve("application.yml", 0, Map.of(), "server.port"));
    }

    @Test
    void hostedProfilesListenOnAllInterfaces() throws IOException {
        assertEquals("0.0.0.0", resolve("application-dev.yml", 0, Map.of(), "server.address"));
        assertEquals("0.0.0.0", resolve("application.yml", productionDocument(), Map.of(), "server.address"));
        // Local testing keeps Spring's default (no fixed address = every interface).
        assertNull(resolve("application.yml", 0, Map.of(), "server.address"));
    }
}
