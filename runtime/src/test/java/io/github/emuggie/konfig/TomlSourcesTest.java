package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.TemplateObject;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class TomlSourcesTest {

    @Test
    void parsesNestedTomlTablesInTemplates() throws Exception {
        var schema = Konfig.ValueObject.builder().template("templates/toml/server.toml").build().loadTemplateSchema();

        assertInstanceOf(TemplateObject.class, schema.root().fields().get("server"));
    }

    @Test
    void loadsNestedTomlTablesAndArrays() throws Exception {
        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.template("templates/toml/server.toml");
        builder.toml.string("""
                [server]
                host = "example.com"
                port = 9090
                tags = ["x", "y"]
                """);

        ServerConfig config = builder.build().build();

        assertEquals("example.com", config.server().host());
        assertEquals(9090, config.server().port());
        assertEquals(List.of("x", "y"), config.server().tags());
    }

    record ServerConfig(Server server) {
    }

    record Server(String host, int port, List<String> tags) {
    }
}
