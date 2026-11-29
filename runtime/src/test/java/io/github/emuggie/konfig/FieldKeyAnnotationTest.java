package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FieldKeyAnnotationTest {

    @Test
    void bindsAnnotatedFieldsFromTheirFormatAndKey() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        Properties properties = new Properties();
        properties.setProperty("pool.size", "12");

        KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class);
        builder.templates("templates/annotation/app.json", "templates/annotation/app.yaml",
                "templates/annotation/app.env", "templates/annotation/app.properties");
        builder.json.string("""
                {
                  "server": { "host": "example.com", "listen": { "port": 8443 } },
                  "admin": { "port": 9443 },
                  "literal": { "a.b": "from-literal", "a": { "c": 7 } }
                }
                """);
        builder.yaml.string("legacy:\n  port: 8001\n");
        builder.property.property(properties);
        builder.env.prefix("KONFIG_UNUSED_PREFIX");

        AppConfig config = builder.build().build();

        assertEquals("example.com", config.server().host());
        assertEquals(8443, config.server().port());
        assertEquals(9443, config.server().adminPort());
        assertEquals(9443, config.server().healthPort());
        assertEquals(8001, config.legacyPort());
        assertEquals(path, config.path());
        assertEquals(path, config.samePath());
        assertEquals(12, config.poolSize());
        assertEquals("from-literal", config.literal().dotted());
        assertEquals(7, config.literal().nested());
    }

    @Test
    void allowsKeysDeclaredByMultipleTemplatesWhenEveryBoundFieldIsAnnotated() throws Exception {
        KonfigLoader.Builder<PerFormatConfig> builder = Konfig.builder(PerFormatConfig.class);
        builder.templates("templates/format/server.json", "templates/format/server.yaml");
        builder.json.string("{\"server\":{\"host\":\"json-host\",\"port\":1}}");
        builder.yaml.string("server:\n  host: yaml-host\n  port: 2\n");

        PerFormatConfig config = builder.build().build();

        assertEquals("json-host", config.jsonHost());
        assertEquals("yaml-host", config.yamlHost());
        assertEquals(1, config.jsonPort());
        assertEquals(2, config.yamlPort());
    }

    @Test
    void rejectsUnannotatedKeysDeclaredByMultipleTemplates() {
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.templates("templates/format/server.json", "templates/format/server.yaml");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("Key 'server.host' is declared in multiple templates"));
    }

    @Test
    void rejectsAnnotatedKeysMissingFromTheTemplateOfTheirFormat() {
        KonfigLoader.Builder<WrongFormatConfig> builder = Konfig.builder(WrongFormatConfig.class);
        builder.template("templates/format/server.json");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains(
                "Key 'server.host' of " + WrongFormatConfig.class.getName()
                        + ".host is not declared by a YAML template (declared by [JSON] templates)"));
    }

    @Test
    void rejectsValuesFromAnotherFormatForAnnotatedKeys() {
        KonfigLoader.Builder<JsonServerConfig> builder = Konfig.builder(JsonServerConfig.class);
        builder.template("templates/format/server.json");
        builder.yaml.string("server:\n  host: localhost\n  port: 8080\n");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("template format for this key is [JSON]"));
    }

    @Test
    void rejectsMoreThanOneKeyAnnotationOnAField() {
        KonfigLoader.Builder<DoubleAnnotatedConfig> builder =
                Konfig.builder(DoubleAnnotatedConfig.class);
        builder.template("templates/format/server.json");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("declares more than one key annotation"));
    }

    @Test
    void rejectsKeyAnnotationsOnObjectFields() {
        KonfigLoader.Builder<AnnotatedObjectConfig> builder =
                Konfig.builder(AnnotatedObjectConfig.class);
        builder.template("templates/format/server.json");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("must be placed on a value field"));
    }

    @Test
    void doesNotRequireParentKeysOfAbsoluteAnnotatedFields() throws Exception {
        KonfigLoader.Builder<RelocatedConfig> builder = Konfig.builder(RelocatedConfig.class);
        builder.template("templates/format/server.json");
        builder.json.string("{\"server\":{\"host\":\"relocated\",\"port\":7000}}");

        RelocatedConfig config = builder.build().build();

        assertEquals("relocated", config.nested().host());
        assertEquals(7000, config.nested().port());
    }

    @Test
    void rejectsEnvironmentVariablesMissingFromEnvTemplates() {
        KonfigLoader.Builder<UndeclaredEnvConfig> builder = Konfig.builder(UndeclaredEnvConfig.class);
        builder.template("templates/annotation/app.env");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains(
                "Environment variable 'NOT_DECLARED' of " + UndeclaredEnvConfig.class.getName()
                        + ".value is not declared by a .env template"));
    }

    @Test
    void rejectsKeysDeclaredAsObjectAndValue() {
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.templates("templates/format/server.json", "templates/annotation/conflict.json");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("Template key 'server' is declared as both an object and a value"));
    }

    @Test
    void rejectsAnnotatedObjectFieldsWithoutDeserializerEvenWithoutTemplates() {
        KonfigLoader.Builder<AnnotatedObjectConfig> builder = Konfig.builder(AnnotatedObjectConfig.class);
        builder.json.string("{\"server\":{\"host\":\"example.com\",\"port\":80}}");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().load());

        assertTrue(exception.getMessage().contains("must be placed on a value field"));
    }

    record AppConfig(
            Server server,
            @Konfig.Yaml(name = "legacy.port") int legacyPort,
            @Konfig.SystemEnv(name = "PATH") String path,
            @Konfig.SystemEnv(name = "PATH") String samePath,
            @Konfig.Properties(name = "pool.size") int poolSize,
            Literal literal) {
    }

    record Server(
            String host,
            @Konfig.Json(name = "listen.port") int port,
            @Konfig.Json(name = "admin.port", relative = false) int adminPort,
            @Konfig.Json(name = "admin.port", relative = false) int healthPort) {
    }

    record Literal(@Konfig.Json(name = "a.b") String dotted, @Konfig.Json(name = "a.c") int nested) {
    }

    record PerFormatConfig(
            @Konfig.Json(name = "server.host") String jsonHost,
            @Konfig.Yaml(name = "server.host") String yamlHost,
            @Konfig.Json(name = "server.port") int jsonPort,
            @Konfig.Yaml(name = "server.port") int yamlPort) {
    }

    record ServerConfig(PlainServer server) {
    }

    record PlainServer(String host, int port) {
    }

    record WrongFormatConfig(
            @Konfig.Yaml(name = "server.host") String host,
            @Konfig.Json(name = "server.port") int port) {
    }

    record JsonServerConfig(
            @Konfig.Json(name = "server.host") String host,
            @Konfig.Json(name = "server.port") int port) {
    }

    record DoubleAnnotatedConfig(
            @Konfig.Json(name = "server.host") @Konfig.Yaml(name = "server.host") String host,
            @Konfig.Json(name = "server.port") int port) {
    }

    record AnnotatedObjectConfig(@Konfig.Json(name = "server") PlainServer server) {
    }

    record RelocatedConfig(Relocated nested) {
    }

    record Relocated(
            @Konfig.Json(name = "server.host", relative = false) String host,
            @Konfig.Json(name = "server.port", relative = false) int port) {
    }

    record UndeclaredEnvConfig(@Konfig.SystemEnv(name = "NOT_DECLARED") String value) {
    }
}
