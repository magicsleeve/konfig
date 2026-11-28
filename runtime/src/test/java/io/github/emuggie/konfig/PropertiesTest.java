package io.github.emuggie.konfig;

import io.github.emuggie.konfig.converter.PropertyNameConverter;
import io.github.emuggie.konfig.converter.SystemEnvNameConverter;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PropertiesTest {

    @Test
    void loadsNestedPropertiesInTheOrderSourcesAreAdded() throws Exception {
        Path firstFile = TestResources.path("/config/properties/first.properties");
        Path secondFile = TestResources.path("/config/properties/second.properties");
        Properties overrides = new Properties();
        overrides.setProperty("server.host", "example.com");

        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.property.file(firstFile);
        builder.property.property(overrides);
        builder.property.file(secondFile);
        ServerConfig config = builder.build().load();

        assertEquals("from-second-file", config.server.host);
        assertEquals(9090, config.server.port);
    }

    @Test
    void loadsPojoWithoutConfigurationAnnotation() throws Exception {
        Konfig.ValueObject.Builder<UnannotatedConfig> builder =
                Konfig.ValueObject.builder(UnannotatedConfig.class);
        builder.property.file(TestResources.path("/config/properties/unannotated.properties"));
        UnannotatedConfig config = builder.build().load();

        assertEquals("loaded", config.name);
    }

    @Test
    void mapsNestedPropertyKeysUsingConfiguredDelimiterAndConverter() throws Exception {
        Path file = TestResources.path("/config/properties/delimited.properties");
        PropertyNameConverter converter = new PropertyNameConverter() {
            @Override
            public String toPropertyKey(String propertyName, String delimiter) {
                return propertyName.replace(".", delimiter);
            }

            @Override
            public String toPropertyName(String propertyKey, String delimiter) {
                return propertyKey.replace(delimiter, ".");
            }
        };

        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.property.delimiter("/").converter(converter).file(file);
        ServerConfig config = builder.build().load();

        assertEquals(8080, config.server.port);
    }

    @Test
    void loadsRecordArraysAndLists() throws Exception {
        Konfig.ValueObject.Builder<CollectionConfig> builder =
                Konfig.ValueObject.builder(CollectionConfig.class);
        builder.property.file(TestResources.path("/config/properties/collections.properties"));

        CollectionConfig config = builder.build().load();

        assertArrayEquals(new int[] {80, 443}, config.server().ports());
        assertEquals(List.of(200, 404), config.server().codes());
        assertEquals(List.of("alpha", "beta"), config.server().tags());
    }

    @Test
    void loadsListOfPojoFromIndexedProperties() throws Exception {
        Konfig.ValueObject.Builder<ServerListConfig> builder =
                Konfig.ValueObject.builder(ServerListConfig.class);
        builder.property.file(TestResources.path("/config/properties/server-list.properties"));

        ServerListConfig config = builder.build().load();

        assertEquals(List.of(new ServerItem("first", 8080), new ServerItem("second", 9090)), config.servers());
    }

    @Test
    void appliesEnvironmentAndPropertiesSourcesInBuilderCallOrder() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        Properties properties = new Properties();
        properties.setProperty("path", "from-properties");

        Konfig.ValueObject.Builder<CombinedConfig> environmentLastBuilder =
                Konfig.ValueObject.builder(CombinedConfig.class);
        environmentLastBuilder.property.property(properties);
        environmentLastBuilder.env.prefix("");
        CombinedConfig environmentLast = environmentLastBuilder.build().load();

        Konfig.ValueObject.Builder<CombinedConfig> propertiesLastBuilder =
                Konfig.ValueObject.builder(CombinedConfig.class);
        propertiesLastBuilder.env.prefix("");
        propertiesLastBuilder.property.property(properties);
        CombinedConfig propertiesLast = propertiesLastBuilder.build().load();

        assertEquals(path, environmentLast.path);
        assertEquals("from-properties", propertiesLast.path);
    }

    @Test
    void mapsEnvironmentNamesUsingConfiguredDelimiterAndConverter() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        SystemEnvNameConverter converter = new SystemEnvNameConverter() {
            @Override
            public String toSystemEnvName(String propertyName, String delimiter) {
                return propertyName.equals("APP::path") && delimiter.equals("::") ? "PATH" : "MISSING";
            }

            @Override
            public String toPropertyName(String systemEnvName, String delimiter) {
                return systemEnvName.toLowerCase();
            }
        };

        Konfig.ValueObject.Builder<CombinedConfig> builder = Konfig.ValueObject.builder(CombinedConfig.class);
        builder.env.delimiter("::").converter(converter).prefix("APP");
        CombinedConfig config = builder.build().load();

        assertEquals(path, config.path);
    }

    static class ServerConfig {
        private Server server;
    }

    static class Server {
        private String host;
        private int port;
    }

    static class UnannotatedConfig {
        private String name;
    }

    static class CombinedConfig {
        private String path;
    }

    record CollectionConfig(CollectionServer server) {
    }

    record CollectionServer(int[] ports, List<Integer> codes, List<String> tags) {
    }

    record ServerListConfig(List<ServerItem> servers) {
    }

    record ServerItem(String name, int port) {
    }
}
