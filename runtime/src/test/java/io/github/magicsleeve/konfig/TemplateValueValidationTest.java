package io.github.magicsleeve.konfig;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateValueValidationTest {

    @Test
    void rejectsYamlValueForKeyDeclaredOnlyByJsonTemplate() {
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.template("templates/format/server.json");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().yaml("server:\n  host: localhost\n  port: 8080\n").build());

        assertTrue(exception.getMessage().contains("template format for this key is [JSON]"));
    }

    @Test
    void allowsYamlWhenTheKeyIsDeclaredByYamlTemplate() throws Exception {
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.template("templates/format/server.yaml");

        ServerConfig config = builder.build().yaml("server:\n  host: from-yaml\n  port: 8080\n").build();

        assertEquals("from-yaml", config.server().host());
        assertEquals(8080, config.server().port());
    }

    @Test
    void rejectsValuesThatDoNotMatchTheDeclaredKeyType() {
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.template("templates/format/server.yaml");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().yaml("server:\n  host: localhost\n  port: not-an-integer\n").build());

        assertTrue(exception.getMessage().contains("expected int but got String"));
    }

    @Test
    void rejectsKeysThatAreNotDeclaredByTheTemplate() {
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.template("templates/format/server.yaml");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().yaml("server:\n  host: localhost\n  port: 8080\n  extra: value\n").build());

        assertTrue(exception.getMessage().contains("key is not declared by the template"));
    }

    record ServerConfig(Server server) {
    }

    record Server(String host, int port) {
    }
}
