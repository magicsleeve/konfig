package io.github.emuggie.konfig;

import io.github.emuggie.konfig.converter.SystemEnvNameConverter;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class EnvironmentSourcesTest {

    @Test
    void loadsEnvironmentValuesWithoutPrefix() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);

        Konfig.ValueObject.Builder<EnvironmentPathConfig> builder =
                Konfig.ValueObject.builder(EnvironmentPathConfig.class);
        builder.env.all();
        EnvironmentPathConfig config = builder.build().load();

        assertEquals(path, config.path());
    }

    @Test
    void prefixDoesNotLoadEnvironmentValuesOutsideThePrefix() throws Exception {
        assumeTrue(System.getenv("PATH") != null);
        SystemEnvNameConverter converter = new SystemEnvNameConverter() {
            @Override
            public String toSystemEnvName(String propertyName, String delimiter) {
                return propertyName;
            }

            @Override
            public String toPropertyName(String systemEnvName, String delimiter) {
                return systemEnvName.equals("PATH") ? "OTHER::path" : systemEnvName;
            }
        };

        Konfig.ValueObject.Builder<EnvironmentPathConfig> builder =
                Konfig.ValueObject.builder(EnvironmentPathConfig.class);
        builder.env.delimiter("::").converter(converter).prefix("APP");
        EnvironmentPathConfig config = builder.build().load();

        assertNull(config.path());
    }

    @Test
    void noneClearsEarlierEnvironmentValuesAndRestoresEarlierSources() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        Properties properties = new Properties();
        properties.setProperty("path", "from-properties");

        Konfig.ValueObject.Builder<EnvironmentPathConfig> builder =
                Konfig.ValueObject.builder(EnvironmentPathConfig.class);
        builder.property.property(properties);
        builder.env.all().none();
        EnvironmentPathConfig config = builder.build().load();

        assertEquals("from-properties", config.path());
    }

    @Test
    void noneDoesNotLoadEnvironmentValues() throws Exception {
        assumeTrue(System.getenv("PATH") != null);

        Konfig.ValueObject.Builder<EnvironmentPathConfig> builder =
                Konfig.ValueObject.builder(EnvironmentPathConfig.class);
        builder.env.none();
        EnvironmentPathConfig config = builder.build().load();

        assertNull(config.path());
    }

    @Test
    void loadsIndexedListOfPojo() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        SystemEnvNameConverter converter = new SystemEnvNameConverter() {
            @Override
            public String toSystemEnvName(String propertyName, String delimiter) {
                return switch (propertyName) {
                    case "APP" -> "APP";
                    case "APP::servers" -> "APP_SERVERS";
                    default -> "UNMATCHED";
                };
            }

            @Override
            public String toPropertyName(String systemEnvName, String delimiter) {
                return switch (systemEnvName) {
                    case "APP" -> "APP";
                    case "PATH" -> "APP::servers::0::name";
                    default -> "";
                };
            }
        };

        Konfig.ValueObject.Builder<EnvironmentListConfig> builder =
                Konfig.ValueObject.builder(EnvironmentListConfig.class);
        builder.env.delimiter("::").converter(converter).prefix("APP");
        EnvironmentListConfig config = builder.build().load();

        assertEquals(List.of(new EnvironmentItem(path)), config.servers());
    }

    record EnvironmentListConfig(List<EnvironmentItem> servers) {
    }

    record EnvironmentItem(String name) {
    }

    record EnvironmentPathConfig(String path) {
    }
}
