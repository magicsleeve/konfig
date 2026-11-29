package io.github.emuggie.konfig;

import io.github.emuggie.konfig.locator.NamingLocator;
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

        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.property.file(firstFile);
        builder.property.property(overrides);
        builder.property.file(secondFile);
        ServerConfig config = builder.build().load();

        assertEquals("from-second-file", config.server.host);
        assertEquals(9090, config.server.port);
    }

    @Test
    void loadsPojoWithoutConfigurationAnnotation() throws Exception {
        KonfigLoader.Builder<UnannotatedConfig> builder =
                Konfig.builder(UnannotatedConfig.class);
        builder.property.file(TestResources.path("/config/properties/unannotated.properties"));
        UnannotatedConfig config = builder.build().load();

        assertEquals("loaded", config.name);
    }

    @Test
    void mapsNestedPropertyKeysUsingConfiguredDelimiter() throws Exception {
        Path file = TestResources.path("/config/properties/delimited.properties");
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.property.setDelimiter("/").file(file);
        ServerConfig config = builder.build().load();

        assertEquals(8080, config.server.port);
    }

    @Test
    void loadsRecordArraysAndLists() throws Exception {
        KonfigLoader.Builder<CollectionConfig> builder =
                Konfig.builder(CollectionConfig.class);
        builder.property.file(TestResources.path("/config/properties/collections.properties"));

        CollectionConfig config = builder.build().load();

        assertArrayEquals(new int[] {80, 443}, config.server().ports());
        assertEquals(List.of(200, 404), config.server().codes());
        assertEquals(List.of("alpha", "beta"), config.server().tags());
    }

    @Test
    void loadsListOfPojoFromIndexedProperties() throws Exception {
        KonfigLoader.Builder<ServerListConfig> builder =
                Konfig.builder(ServerListConfig.class);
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

        KonfigLoader.Builder<CombinedConfig> environmentLastBuilder =
                Konfig.builder(CombinedConfig.class);
        environmentLastBuilder.property.property(properties);
        environmentLastBuilder.env.prefix("");
        CombinedConfig environmentLast = environmentLastBuilder.build().load();

        KonfigLoader.Builder<CombinedConfig> propertiesLastBuilder =
                Konfig.builder(CombinedConfig.class);
        propertiesLastBuilder.env.prefix("");
        propertiesLastBuilder.property.property(properties);
        CombinedConfig propertiesLast = propertiesLastBuilder.build().load();

        assertEquals(path, environmentLast.path);
        assertEquals("from-properties", propertiesLast.path);
    }

    @Test
    void mapsEnvironmentNamesUsingConfiguredLocator() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);

        KonfigLoader.Builder<CombinedConfig> builder = Konfig.builder(CombinedConfig.class);
        builder.env.setDelimiter("::").setLocator(NamingLocator.of(name -> name.toUpperCase())).prefix("");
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
