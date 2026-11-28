package io.github.emuggie.konfig;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateValueValidationTest {

    @Test
    void rejectsYamlValueForKeyDeclaredOnlyByJsonTemplate() {
        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.template("templates/format/server.json");
        builder.yaml.string("server:\n  host: localhost\n  port: 8080\n");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("template format for this key is [JSON]"));
    }

    @Test
    void allowsYamlWhenTheKeyIsDeclaredByJsonAndYamlTemplates() throws Exception {
        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.templates("templates/format/server.json", "templates/format/server.yaml");
        builder.yaml.string("server:\n  host: from-yaml\n  port: 8080\n");

        ServerConfig config = builder.build().build();

        assertEquals("from-yaml", config.server().host());
        assertEquals(8080, config.server().port());
    }

    @Test
    void rejectsValuesThatDoNotMatchTheDeclaredKeyType() {
        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.template("templates/format/server.yaml");
        builder.yaml.string("server:\n  host: localhost\n  port: not-an-integer\n");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("expected INT but got String"));
    }

    @Test
    void rejectsKeysThatAreNotDeclaredByTheTemplate() {
        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.template("templates/format/server.yaml");
        builder.yaml.string("server:\n  host: localhost\n  port: 8080\n  extra: value\n");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("key is not declared by the template"));
    }

    record ServerConfig(Server server) {
    }

    record Server(String host, int port) {
    }
}
