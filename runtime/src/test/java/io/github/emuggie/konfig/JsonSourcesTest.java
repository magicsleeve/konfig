package io.github.emuggie.konfig;

import io.github.emuggie.konfig.converter.CamelCasePropertyNameConverter;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonSourcesTest {

    @Test
    void loadsJsonFromString() throws Exception {
        Konfig.ValueObject.Builder<StringConfig> builder = Konfig.ValueObject.builder(StringConfig.class);
        builder.json.string("{\"name\":\"from-string\"}");

        StringConfig config = builder.build().load();

        assertEquals("from-string", config.name());
    }

    @Test
    void loadsNestedRecordsCollectionsAndUsesExactNamesByDefault() throws Exception {
        Konfig.ValueObject.Builder<JsonConfig> builder = Konfig.ValueObject.builder(JsonConfig.class);
        builder.json.file(TestResources.path("/config/json/config.json"));

        JsonConfig config = builder.build().load();

        assertEquals("from-json", config.serviceName());
        assertEquals("exact", config.server_name());
        assertEquals("preserved", config.alreadyCamelCase());
        assertEquals(List.of(new ServerItem("first", 8080), new ServerItem("second", 9090)), config.servers());
        assertArrayEquals(new int[] {80, 443}, config.ports());
    }

    @Test
    void allowsExplicitCamelCaseConversion() throws Exception {
        Konfig.ValueObject.Builder<CamelCaseConfig> builder =
                Konfig.ValueObject.builder(CamelCaseConfig.class);
        builder.json
                .converter(CamelCasePropertyNameConverter.INSTANCE)
                .file(TestResources.path("/config/json/camel-case.json"));

        CamelCaseConfig config = builder.build().load();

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
