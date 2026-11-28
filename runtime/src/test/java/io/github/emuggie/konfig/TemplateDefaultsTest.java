package io.github.emuggie.konfig;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TemplateDefaultsTest {

    @Test
    void appliesTemplateValuesAsInitialValues() throws Exception {
        Konfig.ValueObject.Builder<AppConfig> builder = Konfig.ValueObject.builder(AppConfig.class);
        builder.templates("templates/defaults/app.yaml", "templates/defaults/app.env");

        AppConfig config = builder.build().build();

        assertEquals("default-name", config.name());
        assertEquals(8080, config.port());
        assertNull(config.createdAt());
        assertNull(config.description());
        assertEquals(List.of("default"), config.tags());
        assertEquals("template-key", config.apiKey());
    }

    @Test
    void sourcesOverrideTemplateValuesIncludingCollections() throws Exception {
        Konfig.ValueObject.Builder<AppConfig> builder = Konfig.ValueObject.builder(AppConfig.class);
        builder.templates("templates/defaults/app.yaml", "templates/defaults/app.env");
        builder.yaml.string("port: 9090\ncreatedAt: 2026-01-01T10:00:00\ntags: [a, b]\n");

        AppConfig config = builder.build().build();

        assertEquals("default-name", config.name());
        assertEquals(9090, config.port());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0), config.createdAt());
        assertEquals(List.of("a", "b"), config.tags());
    }

    record AppConfig(
            String name,
            int port,
            LocalDateTime createdAt,
            String description,
            List<String> tags,
            @Konfig.SystemEnv(name = "API_KEY") String apiKey) {
    }
}
