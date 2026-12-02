package io.github.magicsleeve.konfig.deserializer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

public final class XmlDefaultDeserializer implements XmlDeserializer<Object> {

    public static final XmlDefaultDeserializer INSTANCE = new XmlDefaultDeserializer();

    private XmlDefaultDeserializer() {
    }

    @Override
    public Object deserialize(Element element) {
        List<Element> children = childElements(element);
        if (children.isEmpty()) {
            return element.getTextContent().trim();
        }
        Map<String, List<Element>> grouped = new LinkedHashMap<>();
        for (Element child : children) {
            grouped.computeIfAbsent(name(child), ignored -> new ArrayList<>()).add(child);
        }
        if (grouped.size() == 1) {
            Map.Entry<String, List<Element>> entry = grouped.entrySet().iterator().next();
            if (entry.getValue().size() > 1 || isCollectionWrapper(name(element), entry.getKey())) {
                return entry.getValue().stream().map(this::deserialize).toList();
            }
        }
        Map<String, Object> values = new LinkedHashMap<>();
        grouped.forEach((childName, elements) -> {
            if (elements.size() > 1) {
                values.put(childName, elements.stream().map(this::deserialize).toList());
            } else {
                values.put(childName, deserialize(elements.getFirst()));
            }
        });
        return values;
    }

    public static List<Element> childElements(Element element) {
        List<Element> children = new ArrayList<>();
        NodeList nodes = element.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element child) {
                children.add(child);
            }
        }
        return children;
    }

    public static String name(Element element) {
        return element.getLocalName() == null ? element.getTagName() : element.getLocalName();
    }

    private static boolean isCollectionWrapper(String parent, String child) {
        return parent.equals(child + "s")
                || parent.equals(child + "es")
                || (parent.endsWith("ies") && child.equals(parent.substring(0, parent.length() - 3) + "y"));
    }
}
