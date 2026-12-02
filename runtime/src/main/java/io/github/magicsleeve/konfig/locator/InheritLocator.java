package io.github.magicsleeve.konfig.locator;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.w3c.dom.Element;

public final class InheritLocator implements JsonLocator, YamlLocator, TomlLocator, XmlLocator, PropertiesLocator {

    private InheritLocator() {
    }

    @Override
    public JsonNode locate(String propertyPath, JsonNode root) {
        throw new UnsupportedOperationException("InheritLocator only marks the configured locator");
    }

    @Override
    public Element locate(String propertyPath, Element root) {
        throw new UnsupportedOperationException("InheritLocator only marks the configured locator");
    }

    @Override
    public String locate(String propertyPath, Map<String, String> properties) {
        throw new UnsupportedOperationException("InheritLocator only marks the configured locator");
    }
}
