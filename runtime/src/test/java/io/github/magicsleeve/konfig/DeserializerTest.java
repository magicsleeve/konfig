package io.github.magicsleeve.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.magicsleeve.konfig.locator.KebabCaseLocator;
import io.github.magicsleeve.konfig.deserializer.JsonDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.JsonDeserializer;
import io.github.magicsleeve.konfig.deserializer.PropertiesDeserializer;
import io.github.magicsleeve.konfig.deserializer.SystemEnvDeserializer;
import io.github.magicsleeve.konfig.deserializer.TomlDeserializer;
import io.github.magicsleeve.konfig.deserializer.XmlDeserializer;
import io.github.magicsleeve.konfig.deserializer.YamlDeserializer;
import io.github.magicsleeve.konfig.schema.KonfigCompatibilityException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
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
        KonfigLoader.Builder<NativeConfig> builder = Konfig.builder(NativeConfig.class);
        builder.templates("templates/deserializer/app.json", "templates/deserializer/app.yaml",
                "templates/deserializer/app.toml", "templates/deserializer/app.xml",
                "templates/deserializer/app.properties", "templates/deserializer/app.env");
        java.util.Properties properties = new java.util.Properties();
        properties.setProperty("retry.delay", "PT1S");

        NativeConfig config = builder.build()
                .json("{\"timeout\":\"PT30S\",\"price\":{\"amount\":2500,\"currency\":\"USD\"},"
                        + "\"server\":{\"host\":\"localhost\"}}")
                .yaml("homepage: https://example.com\nservice-name: shop\n")
                .toml("[endpoint]\nhost = \"example.com\"\nport = 443\n")
                .xml("<config><feature name=\"search\" enabled=\"true\"/></config>")
                .properties(properties)
                .env("KONFIG_UNUSED_PREFIX")
                .build();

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
    void appliesLoaderDeserializerToFieldsWithoutTheirOwnDeserializer() throws Exception {
        KonfigLoader.Builder<FormatDefaultConfig> builder = Konfig.builder(FormatDefaultConfig.class);
        builder.template("templates/deserializer/app.json");
        builder.json.setDeserializer(node -> node.isTextual()
                ? node.asText().toUpperCase()
                : JsonDefaultDeserializer.INSTANCE.deserialize(node));

        FormatDefaultConfig config = builder.build()
                .json("{\"timeout\":\"PT30S\",\"price\":{\"amount\":1,\"currency\":\"krw\"},"
                        + "\"server\":{\"host\":\"example.com\"}}")
                .build();

        assertEquals("EXAMPLE.COM", config.server().host());
        assertEquals(Duration.ofSeconds(30), config.timeout());
        assertEquals(new Money(1, "krw"), config.price());
    }

    @Test
    void rejectsDeserializersProducingAnotherType() {
        KonfigLoader.Builder<WrongTypeConfig> builder = Konfig.builder(WrongTypeConfig.class);
        builder.template("templates/deserializer/app.json");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("produces java.time.Duration"));
    }

    @Test
    void prefersExplicitNameOverLocator() {
        KonfigLoader.Builder<NamedConfig> builder = Konfig.builder(NamedConfig.class);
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
            @Konfig.Yaml(locator = KebabCaseLocator.class) String serviceName,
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

    record FormatDefaultConfig(
            @Konfig.Json(deserializer = DurationNode.class) Duration timeout,
            @Konfig.Json(deserializer = MoneyNode.class) Money price,
            Server server) {
    }

    record WrongTypeConfig(
            @Konfig.Json(deserializer = DurationNode.class) String timeout,
            @Konfig.Json(deserializer = MoneyNode.class) Money price,
            Server server) {
    }

    record NamedConfig(
            @Konfig.Yaml(name = "serviceName", locator = KebabCaseLocator.class) String serviceName,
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
        public URI deserialize(JsonNode node) {
            return URI.create(node.asText());
        }
    }

    static final class EndpointTable implements TomlDeserializer<String> {
        @Override
        public String deserialize(JsonNode node) {
            return node.get("host").asText() + ":" + node.get("port").asLong();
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
