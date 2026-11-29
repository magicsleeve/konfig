package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.emuggie.konfig.locator.ExactLocator;
import io.github.emuggie.konfig.locator.JsonLocator;
import io.github.emuggie.konfig.locator.PropertiesLocator;
import io.github.emuggie.konfig.locator.XmlLocator;
import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocatorTest {

    @Test
    void locatesFieldsWithAnnotationLocators() throws Exception {
        KonfigLoader.Builder<LocatedConfig> builder = Konfig.builder(LocatedConfig.class);
        builder.templates("templates/locator/app.json", "templates/locator/app.xml", "templates/locator/app.properties");
        builder.json.string("{\"legacy\":{\"server\":{\"port\":9090}},\"name\":\"orders\"}");
        builder.xml.string("<config><meta><owner>alice</owner></meta></config>");
        java.util.Properties properties = new java.util.Properties();
        properties.setProperty("db.url", "jdbc:h2:mem:app");
        builder.property.property(properties);

        LocatedConfig config = builder.build().load();

        assertEquals(9090, config.port());
        assertEquals("orders", config.name());
        assertEquals("alice", config.owner());
        assertEquals("jdbc:h2:mem:app", config.databaseUrl());
    }

    @Test
    void rejectsLocatorsThatFindNothingInTheTemplate() {
        KonfigLoader.Builder<MissingConfig> builder = Konfig.builder(MissingConfig.class);
        builder.template("templates/locator/app.json");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().load());

        assertTrue(exception.getMessage().contains("not declared by a JSON template"), exception.getMessage());
    }

    @Test
    void appliesConfiguredLocatorToFieldsWithoutAnnotations() throws Exception {
        KonfigLoader.Builder<GlobalConfig> builder = Konfig.builder(GlobalConfig.class);
        builder.template("templates/locator/global.json");
        builder.json.setLocator(new UnderApp());
        builder.json.string("{\"app\":{\"name\":\"real\",\"port\":2,\"retries\":3,"
                + "\"enabled\":false,\"debug\":true}}");

        GlobalConfig config = builder.build().load();

        assertEquals(new GlobalConfig("real", 2, 3, false, true), config);
    }

    record LocatedConfig(
            @Konfig.Json(locator = LegacyPort.class) int port,
            String name,
            @Konfig.Xml(locator = Owner.class) String owner,
            @Konfig.Properties(locator = DatabaseUrl.class) String databaseUrl) {
    }

    record MissingConfig(@Konfig.Json(locator = Nowhere.class) int port, String name) {
    }

    record GlobalConfig(String name, int port, int retries, boolean enabled, boolean debug) {
    }

    static final class LegacyPort implements JsonLocator {
        @Override
        public JsonNode locate(String propertyPath, JsonNode root) {
            return root.at("/legacy/server/" + propertyPath).isMissingNode() ? null : root.at("/legacy/server/" + propertyPath);
        }
    }

    static final class Owner implements XmlLocator {
        @Override
        public Element locate(String propertyPath, Element root) {
            return (Element) root.getElementsByTagName(propertyPath).item(0);
        }
    }

    static final class DatabaseUrl implements PropertiesLocator {
        @Override
        public String locate(String propertyPath, Map<String, String> properties) {
            return properties.containsKey("db.url") ? "db.url" : null;
        }
    }

    static final class Nowhere implements JsonLocator {
        @Override
        public JsonNode locate(String propertyPath, JsonNode root) {
            return null;
        }
    }

    static final class UnderApp implements JsonLocator {
        @Override
        public JsonNode locate(String propertyPath, JsonNode root) {
            JsonNode app = root.get("app");
            return app == null ? null : ExactLocator.INSTANCE.locate(propertyPath, app);
        }
    }
}
