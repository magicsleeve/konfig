package io.github.emuggie.konfig;

import io.github.emuggie.konfig.locator.NamingLocator;
import io.github.emuggie.konfig.schema.TemplateSchema;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

        KonfigLoader.Builder<EnvironmentPathConfig> builder =
                Konfig.builder(EnvironmentPathConfig.class);
        builder.env.all();
        EnvironmentPathConfig config = builder.build().load();

        assertEquals(path, config.path());
    }

    @Test
    void prefixDoesNotLoadEnvironmentValuesOutsideThePrefix() throws Exception {
        assumeTrue(System.getenv("PATH") != null);

        KonfigLoader.Builder<EnvironmentPathConfig> builder =
                Konfig.builder(EnvironmentPathConfig.class);
        builder.env.setDelimiter("::").prefix("APP");
        EnvironmentPathConfig config = builder.build().load();

        assertNull(config.path());
    }

    @Test
    void noneClearsEarlierEnvironmentValuesAndRestoresEarlierSources() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        Properties properties = new Properties();
        properties.setProperty("path", "from-properties");

        KonfigLoader.Builder<EnvironmentPathConfig> builder =
                Konfig.builder(EnvironmentPathConfig.class);
        builder.property.property(properties);
        builder.env.all().none();
        EnvironmentPathConfig config = builder.build().load();

        assertEquals("from-properties", config.path());
    }

    @Test
    void noneDoesNotLoadEnvironmentValues() throws Exception {
        assumeTrue(System.getenv("PATH") != null);

        KonfigLoader.Builder<EnvironmentPathConfig> builder =
                Konfig.builder(EnvironmentPathConfig.class);
        builder.env.none();
        EnvironmentPathConfig config = builder.build().load();

        assertNull(config.path());
    }

    @Test
    void loadsIndexedListOfPojo() throws Exception {
        String path = System.getenv("PATH");
        assumeTrue(path != null);
        KonfigSettings settings = Konfig.Settings.copy();
        settings.systemEnv.setDelimiter("::").setLocator(NamingLocator.of(name -> name.toUpperCase()));
        KonfigEngine engine = new KonfigEngine(settings);
        Map<List<Field>, Object> values = new LinkedHashMap<>();
        engine.applyEnvironment(EnvironmentListConfig.class, Map.of("APP::SERVERS::0::NAME", path), "APP",
                TemplateSchema.EMPTY, values);
        EnvironmentListConfig config = engine.instantiate(EnvironmentListConfig.class, List.of(), values);

        assertEquals(List.of(new EnvironmentItem(path)), config.servers());
    }

    record EnvironmentListConfig(List<EnvironmentItem> servers) {
    }

    record EnvironmentItem(String name) {
    }

    record EnvironmentPathConfig(String path) {
    }
}
