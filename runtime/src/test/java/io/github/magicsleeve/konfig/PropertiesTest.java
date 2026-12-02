package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.locator.NamingLocator;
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
        ServerConfig config = builder.build().file(firstFile).properties(overrides).file(secondFile).load();

        assertEquals("from-second-file", config.server.host);
        assertEquals(9090, config.server.port);
    }

    @Test
    void loadsPojoWithoutConfigurationAnnotation() throws Exception {
        KonfigLoader.Builder<UnannotatedConfig> builder =
                Konfig.builder(UnannotatedConfig.class);
        UnannotatedConfig config = builder.build()
                .file(TestResources.path("/config/properties/unannotated.properties"))
                .load();

        assertEquals("loaded", config.name);
    }

    @Test
    void mapsNestedPropertyKeysUsingConfiguredDelimiter() throws Exception {
        Path file = TestResources.path("/config/properties/delimited.properties");
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);
        builder.property.setDelimiter("/");
        ServerConfig config = builder.build().file(file).load();

        assertEquals(8080, config.server.port);
    }

    @Test
    void loadsRecordArraysAndLists() throws Exception {
        KonfigLoader.Builder<CollectionConfig> builder =
                Konfig.builder(CollectionConfig.class);

        CollectionConfig config = builder.build()
                .file(TestResources.path("/config/properties/collections.properties"))
                .load();

        assertArrayEquals(new int[] {80, 443}, config.server().ports());
        assertEquals(List.of(200, 404), config.server().codes());
        assertEquals(List.of("alpha", "beta"), config.server().tags());
    }

    @Test
    void loadsListOfPojoFromIndexedProperties() throws Exception {
        KonfigLoader.Builder<ServerListConfig> builder =
                Konfig.builder(ServerListConfig.class);

        ServerListConfig config = builder.build()
                .file(TestResources.path("/config/properties/server-list.properties"))
                .load();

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
        CombinedConfig environmentLast = environmentLastBuilder.build().properties(properties).env("").load();

        KonfigLoader.Builder<CombinedConfig> propertiesLastBuilder =
                Konfig.builder(CombinedConfig.class);
        CombinedConfig propertiesLast = propertiesLastBuilder.build().env("").properties(properties).load();

        assertEquals(path, environmentLast.path);
        assertEquals("from-properties", propertiesLast.path);
    }

    @Test
    void mapsEnvironmentNamesUsingConfiguredLocator() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);

        KonfigLoader.Builder<CombinedConfig> builder = Konfig.builder(CombinedConfig.class);
        builder.env.setDelimiter("::").setLocator(NamingLocator.of(name -> name.toUpperCase()));
        CombinedConfig config = builder.build().env("").load();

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
