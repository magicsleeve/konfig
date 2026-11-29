package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateTypesTest {

    @Test
    void appliesDefaultsFromASeparateSourceBeforeLaterSources() throws Exception {
        KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class);
        builder.templates("templates/defaults/app.yaml", "templates/defaults/app.env");
        builder.resource("config/defaults/app.yaml");
        builder.yaml.string("port: 9090\ncreatedAt: 2026-01-01T10:00:00\n");

        AppConfig config = builder.build().build();

        assertEquals("default-name", config.name());
        assertEquals(9090, config.port());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0), config.createdAt());
        assertNull(config.description());
        assertEquals(List.of("default"), config.tags());
    }

    @Test
    void leavesValuesWithoutSourcesEmpty() throws Exception {
        KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class);
        builder.templates("templates/defaults/app.yaml", "templates/defaults/app.env");

        AppConfig config = builder.build().build();

        assertNull(config.name());
        assertEquals(0, config.port());
        assertNull(config.tags());
    }

    @Test
    void rejectsLiteralValuesInTemplates() {
        assertTemplateError("templates/defaults/literal.yaml", "expected a type name but found the literal 8080");
    }

    @Test
    void rejectsNullInTemplates() {
        assertTemplateError("templates/defaults/null.yaml", "expected a type name but found null");
    }

    @Test
    void rejectsUnknownTypeNames() {
        assertTemplateError("templates/defaults/unknown.yaml", "expected a type name but found 'integer'");
    }

    @Test
    void rejectsPropertiesWithoutTemplateKeys() {
        KonfigLoader.Builder<ExtraConfig> builder = Konfig.builder(ExtraConfig.class);
        builder.template("templates/defaults/app.yaml");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains(".region has no template key"), exception.getMessage());
    }

    @Test
    void ignoresTransientFields() throws Exception {
        KonfigLoader.Builder<StatefulConfig> builder = Konfig.builder(StatefulConfig.class);
        builder.template("templates/defaults/app.yaml");
        builder.resource("config/defaults/app.yaml");

        StatefulConfig config = builder.build().build();

        assertEquals("default-name", config.name);
        assertNull(config.cache);
    }

    private static void assertTemplateError(String template, String message) {
        KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class);
        builder.template(template);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains(message), exception.getMessage());
    }

    record AppConfig(
            String name,
            int port,
            LocalDateTime createdAt,
            String description,
            List<String> tags,
            @Konfig.SystemEnv(name = "API_KEY") String apiKey) {
    }

    record ExtraConfig(
            String name,
            int port,
            LocalDateTime createdAt,
            String description,
            List<String> tags,
            String region) {
    }

    static class StatefulConfig {
        private String name;
        private int port;
        private LocalDateTime createdAt;
        private String description;
        private List<String> tags;
        private transient String cache;
    }
}
