package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.emuggie.konfig.converter.CamelCasePropertyNameConverter;
import io.github.emuggie.konfig.deserializer.JsonDeserializer;
import io.github.emuggie.konfig.deserializer.PropertiesDeserializer;
import io.github.emuggie.konfig.deserializer.SystemEnvDeserializer;
import io.github.emuggie.konfig.deserializer.TomlDeserializer;
import io.github.emuggie.konfig.deserializer.XmlDeserializer;
import io.github.emuggie.konfig.deserializer.YamlDeserializer;
import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.tomlj.TomlTable;
import org.w3c.dom.Element;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class DeserializerTest {

    @Test
    void passesFormatNativeNodesToDeserializers() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        Konfig.ValueObject.Builder<NativeConfig> builder = Konfig.ValueObject.builder(NativeConfig.class);
        builder.templates("templates/deserializer/app.json", "templates/deserializer/app.yaml",
                "templates/deserializer/app.toml", "templates/deserializer/app.xml",
                "templates/deserializer/app.properties", "templates/deserializer/app.env");
        builder.json.string("{\"timeout\":\"PT30S\",\"price\":{\"amount\":2500,\"currency\":\"USD\"}}");
        builder.toml.string("[endpoint]\nhost = \"example.com\"\nport = 443\n");
        builder.env.prefix("KONFIG_UNUSED_PREFIX");

        NativeConfig config = builder.build().build();

        assertEquals(Duration.ofSeconds(30), config.timeout());
        assertEquals(new Money(2500, "USD"), config.price());
        assertEquals(URI.create("https://example.com"), config.homepage());
        assertEquals("example.com:443", config.endpoint());
        assertEquals("search=true", config.feature());
        assertEquals(Duration.ofSeconds(1), config.retryDelay());
        assertEquals(Path.of(path), config.path());
        assertEquals("localhost", config.server().host());
        assertEquals("shop", config.serviceName());
    }

    @Test
    void rejectsDeserializersProducingAnotherType() {
        Konfig.ValueObject.Builder<WrongTypeConfig> builder = Konfig.ValueObject.builder(WrongTypeConfig.class);
        builder.template("templates/deserializer/app.json");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("produces java.time.Duration"));
    }

    @Test
    void prefersExplicitNameOverConverter() {
        Konfig.ValueObject.Builder<NamedConfig> builder = Konfig.ValueObject.builder(NamedConfig.class);
        builder.template("templates/deserializer/app.yaml");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("Key 'serviceName'"));
    }

    record NativeConfig(
            @Konfig.Json(deserializer = DurationNode.class) Duration timeout,
            @Konfig.Json(deserializer = MoneyNode.class) Money price,
            Server server,
            @Konfig.Yaml(deserializer = UriValue.class) URI homepage,
            @Konfig.Yaml(converter = CamelCasePropertyNameConverter.class) String serviceName,
            @Konfig.Toml(deserializer = EndpointTable.class) String endpoint,
            @Konfig.Xml(deserializer = FeatureElement.class) String feature,
            @Konfig.Properties(name = "retry.delay", deserializer = DurationText.class) Duration retryDelay,
            @Konfig.SystemEnv(deserializer = PathValue.class) Path path,
            @Konfig.SystemEnv String workDir) {
    }

    record Server(@Konfig.Json String host) {
    }

    record Money(long amount, String currency) {
    }

    record WrongTypeConfig(
            @Konfig.Json(deserializer = DurationNode.class) String timeout,
            @Konfig.Json(deserializer = MoneyNode.class) Money price,
            Server server) {
    }

    record NamedConfig(
            @Konfig.Yaml(name = "serviceName", converter = CamelCasePropertyNameConverter.class) String serviceName,
            @Konfig.Yaml String homepage) {
    }

    static final class DurationNode implements JsonDeserializer<Duration> {
        @Override
        public Duration deserialize(JsonNode node) {
            return Duration.parse(node.asText());
        }
    }

    static final class MoneyNode implements JsonDeserializer<Money> {
        @Override
        public Money deserialize(JsonNode node) {
            return new Money(node.get("amount").asLong(), node.get("currency").asText());
        }
    }

    static final class UriValue implements YamlDeserializer<URI> {
        @Override
        public URI deserialize(Object value) {
            return URI.create((String) value);
        }
    }

    static final class EndpointTable implements TomlDeserializer<String> {
        @Override
        public String deserialize(Object value) {
            TomlTable table = (TomlTable) value;
            return table.getString("host") + ":" + table.getLong("port");
        }
    }

    static final class FeatureElement implements XmlDeserializer<String> {
        @Override
        public String deserialize(Element element) {
            return element.getAttribute("name") + "=" + element.getAttribute("enabled");
        }
    }

    static final class DurationText implements PropertiesDeserializer<Duration> {
        @Override
        public Duration deserialize(Object value) {
            return Duration.parse((String) value);
        }
    }

    static final class PathValue implements SystemEnvDeserializer<Path> {
        @Override
        public Path deserialize(String value) {
            return Path.of(value);
        }
    }
}
