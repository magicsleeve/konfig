package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.emuggie.konfig.deserializer.XmlDefaultDeserializer;
import java.util.List;
import java.util.Map;
import org.tomlj.TomlTable;
import org.w3c.dom.Element;

final class NativeNodes {

    static final Object MISSING = new Object();

    record RepeatedElements(Element parent, List<Element> elements) {
    }

    private NativeNodes() {
    }

    static Object find(Object node, String key) {
        Object literal = child(node, key);
        if (literal != MISSING) {
            return literal;
        }
        int separator = key.indexOf('.');
        if (separator < 0) {
            return MISSING;
        }
        Object child = child(node, key.substring(0, separator));
        return child == MISSING ? MISSING : find(child, key.substring(separator + 1));
    }

    private static Object child(Object node, String key) {
        if (node instanceof JsonNode json) {
            return json.isObject() && json.has(key) ? json.get(key) : MISSING;
        }
        if (node instanceof TomlTable table) {
            List<String> path = List.of(key);
            return table.contains(path) ? table.get(path) : MISSING;
        }
        if (node instanceof Map<?, ?> mapping) {
            return mapping.containsKey(key) ? mapping.get(key) : MISSING;
        }
        if (node instanceof Element element) {
            List<Element> matches = XmlDefaultDeserializer.childElements(element).stream()
                    .filter(child -> XmlDefaultDeserializer.name(child).equals(key))
                    .toList();
            if (matches.isEmpty()) {
                return MISSING;
            }
            return matches.size() == 1 ? matches.getFirst() : new RepeatedElements(element, matches);
        }
        return MISSING;
    }
}
