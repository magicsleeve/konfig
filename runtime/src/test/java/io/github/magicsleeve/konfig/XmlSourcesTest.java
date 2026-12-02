package io.github.magicsleeve.konfig;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class XmlSourcesTest {

    @Test
    void loadsXmlFromString() throws Exception {
        KonfigLoader.Builder<StringConfig> builder = Konfig.builder(StringConfig.class);

        StringConfig config = builder.build().xml("<config><name>from-string</name></config>").load();

        assertEquals("from-string", config.name());
    }

    @Test
    void loadsNestedValues() throws Exception {
        KonfigLoader.Builder<ServerConfig> builder = Konfig.builder(ServerConfig.class);

        ServerConfig config = builder.build().file(TestResources.path("/config/xml/nested.xml")).load();

        assertEquals("from-xml", config.server().host());
    }

    @Test
    void loadsRecordCollectionsAndListOfPojo() throws Exception {
        KonfigLoader.Builder<CollectionConfig> collectionsBuilder =
                Konfig.builder(CollectionConfig.class);
        CollectionConfig collections = collectionsBuilder.build()
                .file(TestResources.path("/config/xml/collections.xml"))
                .load();

        KonfigLoader.Builder<ServerListConfig> serversBuilder =
                Konfig.builder(ServerListConfig.class);
        ServerListConfig servers = serversBuilder.build()
                .file(TestResources.path("/config/xml/server-list.xml"))
                .load();

        assertArrayEquals(new int[] {80, 443}, collections.server().ports());
        assertEquals(List.of(200, 404), collections.server().codes());
        assertEquals(List.of("alpha", "beta"), collections.server().tags());
        assertEquals(List.of(new ServerItem("first", 8080), new ServerItem("second", 9090)), servers.servers());
    }

    record ServerConfig(Server server) {
    }

    record Server(String host) {
    }

    record CollectionConfig(CollectionServer server) {
    }

    record CollectionServer(int[] ports, List<Integer> codes, List<String> tags) {
    }

    record ServerListConfig(List<ServerItem> servers) {
    }

    record ServerItem(String name, int port) {
    }

    record StringConfig(String name) {
    }
}
