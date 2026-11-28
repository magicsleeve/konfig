package io.github.emuggie.konfig;

import io.github.emuggie.konfig.converter.CamelCasePropertyNameConverter;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class YamlSourcesTest {

    @Test
    void loadsYamlFromString() throws Exception {
        Konfig.ValueObject.Builder<StringConfig> builder = Konfig.ValueObject.builder(StringConfig.class);
        builder.yaml.string("name: from-string");

        StringConfig config = builder.build().load();

        assertEquals("from-string", config.name());
    }

    @Test
    void loadsNestedValues() throws Exception {
        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.yaml.file(TestResources.path("/config/yaml/nested.yaml"));

        ServerConfig config = builder.build().load();

        assertEquals("gateway", config.serviceName());
        assertEquals("exact", config.server_name());
        assertEquals("from-yaml", config.server().host());
        assertEquals(8080, config.server().port());
    }

    @Test
    void allowsExplicitCamelCaseConversion() throws Exception {
        Konfig.ValueObject.Builder<CamelCaseConfig> builder =
                Konfig.ValueObject.builder(CamelCaseConfig.class);
        builder.yaml
                .converter(CamelCasePropertyNameConverter.INSTANCE)
                .file(TestResources.path("/config/yaml/camel-case.yaml"));

        CamelCaseConfig config = builder.build().load();

        assertEquals("from-camel-case", config.serviceName());
    }

    @Test
    void loadsRecordCollectionsAndListOfPojo() throws Exception {
        Konfig.ValueObject.Builder<CollectionConfig> collectionsBuilder =
                Konfig.ValueObject.builder(CollectionConfig.class);
        collectionsBuilder.yaml.file(TestResources.path("/config/yaml/collections.yaml"));
        CollectionConfig collections = collectionsBuilder.build().load();

        Konfig.ValueObject.Builder<ServerListConfig> serversBuilder =
                Konfig.ValueObject.builder(ServerListConfig.class);
        serversBuilder.yaml.file(TestResources.path("/config/yaml/server-list.yaml"));
        ServerListConfig servers = serversBuilder.build().load();

        assertArrayEquals(new int[] {80, 443}, collections.server().ports());
        assertEquals(List.of(200, 404), collections.server().codes());
        assertEquals(List.of("alpha", "beta"), collections.server().tags());
        assertEquals(List.of(new ServerItem("first", 8080), new ServerItem("second", 9090)), servers.servers());
    }

    record ServerConfig(String serviceName, String server_name, Server server) {
    }

    record Server(String host, int port) {
    }

    record CollectionConfig(CollectionServer server) {
    }

    record CollectionServer(int[] ports, List<Integer> codes, List<String> tags) {
    }

    record ServerListConfig(List<ServerItem> servers) {
    }

    record ServerItem(String name, int port) {
    }

    record CamelCaseConfig(String serviceName) {
    }

    record StringConfig(String name) {
    }
}
