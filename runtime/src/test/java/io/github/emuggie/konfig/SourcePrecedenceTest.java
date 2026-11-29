package io.github.emuggie.konfig;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SourcePrecedenceTest {

    @Test
    void laterSourcesOverrideEarlierSourcesAcrossAllFormats() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);

        KonfigLoader.Builder<Configuration> builder =
                Konfig.builder(Configuration.class);
        builder.property
                .setDelimiter("/")
                .file(TestResources.path("/config/properties/all-sources.properties"));
        builder.yaml.file(TestResources.path("/config/yaml/all-sources.yaml"));
        builder.xml.file(TestResources.path("/config/xml/all-sources.xml"));
        builder.json.file(TestResources.path("/config/json/all-sources.json"));
        builder.env.setDelimiter("::").prefix("APP");

        Configuration config = builder.build().load();

        assertEquals("from-properties", config.server().name());
        assertEquals(path, config.server().host());
        assertEquals(9000, config.server().port());
    }

    record Configuration(Server server) {
    }

    record Server(String name, @Konfig.SystemEnv(name = "PATH") String host, int port) {
    }
}
