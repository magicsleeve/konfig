package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.emuggie.konfig.deserializer.XmlDefaultDeserializer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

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

    static String pathOf(JsonNode root, JsonNode target) {
        if (target == null) {
            return null;
        }
        List<String> segments = new ArrayList<>();
        return collectPath(root, target, segments) ? String.join(".", segments) : null;
    }

    static String pathOf(Element root, Element target) {
        if (target == null) {
            return null;
        }
        List<String> segments = new ArrayList<>();
        Node current = target;
        while (current != root) {
            if (!(current instanceof Element element)) {
                return null;
            }
            segments.addFirst(XmlDefaultDeserializer.name(element));
            current = current.getParentNode();
        }
        return String.join(".", segments);
    }

    private static boolean collectPath(JsonNode node, JsonNode target, List<String> segments) {
        if (node == target) {
            return true;
        }
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                segments.add(field.getKey());
                if (collectPath(field.getValue(), target, segments)) {
                    return true;
                }
                segments.removeLast();
            }
        } else if (node.isArray()) {
            for (int index = 0; index < node.size(); index++) {
                segments.add(String.valueOf(index));
                if (collectPath(node.get(index), target, segments)) {
                    return true;
                }
                segments.removeLast();
            }
        }
        return false;
    }

    private static Object child(Object node, String key) {
        if (node instanceof JsonNode json) {
            return json.isObject() && json.has(key) ? json.get(key) : MISSING;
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
