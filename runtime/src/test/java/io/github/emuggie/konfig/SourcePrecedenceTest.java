package io.github.emuggie.konfig;

import io.github.emuggie.konfig.converter.PropertyNameConverter;
import io.github.emuggie.konfig.converter.SystemEnvNameConverter;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SourcePrecedenceTest {

    @Test
    void laterSourcesOverrideEarlierSourcesAcrossAllFormats() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);

        PropertyNameConverter propertyConverter = new PropertyNameConverter() {
            @Override
            public String toPropertyKey(String propertyName, String delimiter) {
                return propertyName.replace(".", delimiter);
            }

            @Override
            public String toPropertyName(String propertyKey, String delimiter) {
                return propertyKey.replace(delimiter, ".");
            }
        };
        SystemEnvNameConverter environmentConverter = new SystemEnvNameConverter() {
            @Override
            public String toSystemEnvName(String propertyName, String delimiter) {
                return propertyName.equals("APP::server::host") && delimiter.equals("::") ? "PATH" : "MISSING";
            }

            @Override
            public String toPropertyName(String systemEnvName, String delimiter) {
                return systemEnvName.toLowerCase().replace(delimiter, ".");
            }
        };

        Konfig.ValueObject.Builder<Configuration> builder =
                Konfig.ValueObject.builder(Configuration.class);
        builder.property
                .delimiter("/")
                .converter(propertyConverter)
                .file(TestResources.path("/config/properties/all-sources.properties"));
        builder.yaml.file(TestResources.path("/config/yaml/all-sources.yaml"));
        builder.xml.file(TestResources.path("/config/xml/all-sources.xml"));
        builder.json.file(TestResources.path("/config/json/all-sources.json"));
        builder.env.delimiter("::").converter(environmentConverter).prefix("APP");

        Configuration config = builder.build().load();

        assertEquals("from-properties", config.server().name());
        assertEquals(path, config.server().host());
        assertEquals(9000, config.server().port());
    }

    record Configuration(Server server) {
    }

    record Server(String name, String host, int port) {
    }
}
