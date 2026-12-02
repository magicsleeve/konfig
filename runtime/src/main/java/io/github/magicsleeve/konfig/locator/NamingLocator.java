package io.github.magicsleeve.konfig.locator;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

public abstract class NamingLocator implements JsonLocator, YamlLocator, TomlLocator, XmlLocator, PropertiesLocator {

    protected NamingLocator() {
    }

    public static NamingLocator of(UnaryOperator<String> naming) {
        Objects.requireNonNull(naming, "naming");
        return new NamingLocator() {
            @Override
            public String name(String fieldName) {
                return naming.apply(fieldName);
            }
        };
    }

    public abstract String name(String fieldName);

    public final List<String> segments(String propertyPath) {
        List<String> segments = new ArrayList<>();
        for (String segment : propertyPath.split("\\.", -1)) {
            segments.add(isIndex(segment) ? segment : name(segment));
        }
        return segments;
    }

    public final String key(String propertyPath) {
        return propertyPath.isEmpty() ? propertyPath : String.join(".", segments(propertyPath));
    }

    @Override
    public final JsonNode locate(String propertyPath, JsonNode root) {
        JsonNode node = root;
        for (String segment : segments(propertyPath)) {
            if (node == null) {
                return null;
            }
            node = node.isArray() && isIndex(segment) ? node.get(Integer.parseInt(segment)) : node.get(segment);
        }
        return node;
    }

    @Override
    public final Element locate(String propertyPath, Element root) {
        Element element = root;
        for (String segment : segments(propertyPath)) {
            element = child(element, segment);
            if (element == null) {
                return null;
            }
        }
        return element;
    }

    @Override
    public final String locate(String propertyPath, Map<String, String> properties) {
        String key = key(propertyPath);
        if (properties.containsKey(key)) {
            return key;
        }
        String prefix = key + ".";
        return properties.keySet().stream().anyMatch(name -> name.startsWith(prefix)) ? key : null;
    }

    private static Element child(Element parent, String name) {
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element child && name.equals(localName(child))) {
                return child;
            }
        }
        return null;
    }

    private static String localName(Element element) {
        return element.getLocalName() == null ? element.getTagName() : element.getLocalName();
    }

    private static boolean isIndex(String segment) {
        return !segment.isEmpty() && segment.chars().allMatch(Character::isDigit);
    }
}
