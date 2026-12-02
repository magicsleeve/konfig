package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.schema.KonfigCompatibilityException;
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

        AppConfig config = builder.build()
                .resource("config/defaults/app.yaml")
                .yaml("port: 9090\ncreatedAt: 2026-01-01T10:00:00\n")
                .build();

        assertEquals("default-name", config.name());
        assertEquals(9090, config.port());
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0), config.createdAt());
        assertNull(config.description());
        assertEquals(List.of("default"), config.tags());
    }

    @Test
    void appliesTemplateDefaultsBeforeSources() throws Exception {
        KonfigLoader<AppConfig> loader = Konfig.builder(AppConfig.class)
                .templates("templates/defaults/app.yaml", "templates/defaults/app.env")
                .build();

        AppConfig defaults = loader.yaml("name: svc\ntags: [a]\n").build();
        AppConfig overridden = loader.yaml("name: svc\nport: 9090\ntags: [a]\n").build();

        assertEquals(8080, defaults.port());
        assertEquals("template-key", defaults.apiKey());
        assertNull(defaults.description());
        assertEquals(9090, overridden.port());
    }

    @Test
    void rejectsMissingRequiredValuesAfterAllSources() {
        KonfigLoader<AppConfig> loader = Konfig.builder(AppConfig.class)
                .templates("templates/defaults/app.yaml", "templates/defaults/app.env")
                .build();

        IllegalStateException exception = assertThrows(IllegalStateException.class, loader::build);

        assertTrue(exception.getMessage().contains("YAML 'name'"), exception.getMessage());
        assertTrue(exception.getMessage().contains("YAML 'tags'"), exception.getMessage());
        assertTrue(!exception.getMessage().contains("'port'"), exception.getMessage());
        assertTrue(!exception.getMessage().contains("'description'"), exception.getMessage());
    }

    @Test
    void rejectsMissingRequiredFieldsInsideCollectionElements() {
        KonfigLoader<ItemsConfig> loader = Konfig.builder(ItemsConfig.class)
                .template("templates/defaults/items.yaml")
                .build()
                .yaml("items:\n  - name: first\n  - label: second\n");

        IllegalStateException exception = assertThrows(IllegalStateException.class, loader::build);

        assertTrue(exception.getMessage().contains("YAML 'items'[1].name"), exception.getMessage());
    }

    @Test
    void rejectsNullablePrimitives() {
        assertTemplateError("templates/defaults/nullable-primitive.yaml", "Primitive type 'int' cannot be nullable");
    }

    @Test
    void rejectsDefaultsCombinedWithNullable() {
        assertTemplateError("templates/defaults/default-nullable.yaml", "cannot declare both a default value and '?'");
    }

    @Test
    void rejectsDefaultsThatDoNotMatchTheType() {
        assertTemplateError("templates/defaults/bad-default.yaml", "Default value 'abc' is not a valid int");
    }

    @Test
    void rejectsDefaultsOnMaps() {
        assertTemplateError("templates/defaults/map-default.yaml", "a Map type cannot declare a default value");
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

        StatefulConfig config = builder.build().resource("config/defaults/app.yaml").build();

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

    record ItemsConfig(List<Item> items) {
    }

    record Item(String name, String label) {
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
