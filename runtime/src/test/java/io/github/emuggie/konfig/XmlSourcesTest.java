package io.github.emuggie.konfig;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class XmlSourcesTest {

    @Test
    void loadsXmlFromString() throws Exception {
        Konfig.ValueObject.Builder<StringConfig> builder = Konfig.ValueObject.builder(StringConfig.class);
        builder.xml.string("<config><name>from-string</name></config>");

        StringConfig config = builder.build().load();

        assertEquals("from-string", config.name());
    }

    @Test
    void loadsNestedValues() throws Exception {
        Konfig.ValueObject.Builder<ServerConfig> builder = Konfig.ValueObject.builder(ServerConfig.class);
        builder.xml.file(TestResources.path("/config/xml/nested.xml"));

        ServerConfig config = builder.build().load();

        assertEquals("from-xml", config.server().host());
    }

    @Test
    void loadsRecordCollectionsAndListOfPojo() throws Exception {
        Konfig.ValueObject.Builder<CollectionConfig> collectionsBuilder =
                Konfig.ValueObject.builder(CollectionConfig.class);
        collectionsBuilder.xml.file(TestResources.path("/config/xml/collections.xml"));
        CollectionConfig collections = collectionsBuilder.build().load();

        Konfig.ValueObject.Builder<ServerListConfig> serversBuilder =
                Konfig.ValueObject.builder(ServerListConfig.class);
        serversBuilder.xml.file(TestResources.path("/config/xml/server-list.xml"));
        ServerListConfig servers = serversBuilder.build().load();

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
