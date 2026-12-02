package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.locator.KebabCaseLocator;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonSourcesTest {

    @Test
    void loadsJsonFromString() throws Exception {
        KonfigLoader.Builder<StringConfig> builder = Konfig.builder(StringConfig.class);

        StringConfig config = builder.build().json("{\"name\":\"from-string\"}").load();

        assertEquals("from-string", config.name());
    }

    @Test
    void loadsNestedRecordsCollectionsAndUsesExactNamesByDefault() throws Exception {
        KonfigLoader.Builder<JsonConfig> builder = Konfig.builder(JsonConfig.class);

        JsonConfig config = builder.build().file(TestResources.path("/config/json/config.json")).load();

        assertEquals("from-json", config.serviceName());
        assertEquals("exact", config.server_name());
        assertEquals("preserved", config.alreadyCamelCase());
        assertEquals(List.of(new ServerItem("first", 8080), new ServerItem("second", 9090)), config.servers());
        assertArrayEquals(new int[] {80, 443}, config.ports());
    }

    @Test
    void allowsExplicitCamelCaseConversion() throws Exception {
        KonfigLoader.Builder<CamelCaseConfig> builder =
                Konfig.builder(CamelCaseConfig.class);
        builder.json.setLocator(KebabCaseLocator.INSTANCE);

        CamelCaseConfig config = builder.build()
                .file(TestResources.path("/config/json/camel-case.json"))
                .load();

        assertEquals("from-camel-case", config.serviceName());
    }

    record JsonConfig(String serviceName, String server_name, String alreadyCamelCase, List<ServerItem> servers, int[] ports) {
    }

    record ServerItem(String name, int port) {
    }

    record CamelCaseConfig(String serviceName) {
    }

    record StringConfig(String name) {
    }
}
