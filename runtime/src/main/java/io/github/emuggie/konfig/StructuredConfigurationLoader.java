package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

final class StructuredConfigurationLoader {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private StructuredConfigurationLoader() {
    }

    static Map<String, Object> loadYaml(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return loadYaml(input);
        }
    }

    static Map<String, Object> loadYamlTree(InputStream input) {
        Object document = newYaml().load(input);
        if (document == null) {
            return Map.of();
        }
        if (!(document instanceof Map<?, ?> mapping)) {
            throw new IllegalArgumentException("YAML configuration root must be a mapping");
        }
        return normalizeTreeMap(mapping, "YAML configuration keys must be strings");
    }

    static Map<String, Object> loadYaml(String source) {
        return flattenYaml(newYaml().load(Objects.requireNonNull(source, "source")));
    }

    static Map<String, Object> loadYaml(InputStream input) {
        return flattenYaml(newYaml().load(input));
    }

    private static Yaml newYaml() {
        return new Yaml(new SafeConstructor(new LoaderOptions()));
    }

    private static Map<String, Object> flattenYaml(Object document) {
        Map<String, Object> values = new LinkedHashMap<>();
        flattenYaml(document, new ArrayList<>(), values);
        return values;
    }

    static Map<String, Object> loadJson(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return loadJson(input);
        }
    }

    static Map<String, Object> loadJson(InputStream input) throws IOException {
        return flattenJson(JSON_MAPPER.readValue(input, Object.class));
    }

    static Map<String, Object> loadJsonTree(InputStream input) throws IOException {
        Object document = JSON_MAPPER.readValue(input, Object.class);
        if (!(document instanceof Map<?, ?> mapping)) {
            throw new IllegalArgumentException("JSON configuration root must be an object");
        }
        return normalizeTreeMap(mapping, "JSON configuration keys must be strings");
    }

    static Map<String, Object> loadJson(String source) throws IOException {
        return flattenJson(JSON_MAPPER.readValue(Objects.requireNonNull(source, "source"), Object.class));
    }

    static Map<String, Object> loadToml(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return loadToml(input);
        }
    }

    static Map<String, Object> loadToml(InputStream input) throws IOException {
        return flattenToml(parseToml(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
    }

    static Map<String, Object> loadTomlTree(InputStream input) throws IOException {
        return tomlTree(parseToml(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
    }

    static Map<String, Object> loadToml(String source) throws IOException {
        return flattenToml(parseToml(Objects.requireNonNull(source, "source")));
    }

    private static TomlParseResult parseToml(String source) throws IOException {
        TomlParseResult result = Toml.parse(source);
        if (result.hasErrors()) {
            throw new IOException("Unable to parse TOML configuration: " + result.errors());
        }
        return result;
    }

    private static Map<String, Object> tomlTree(TomlParseResult result) {
        return normalizeTreeMap(result.toMap(), "TOML configuration keys must be strings");
    }

    private static Map<String, Object> flattenToml(TomlParseResult result) {
        Map<String, Object> values = new LinkedHashMap<>();
        flatten(tomlTree(result), new ArrayList<>(), values);
        return values;
    }

    private static Map<String, Object> flattenJson(Object document) {
        if (!(document instanceof Map<?, ?> mapping)) {
            throw new IllegalArgumentException("JSON configuration root must be an object");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        flatten(mapping, new ArrayList<>(), values);
        return values;
    }

    static Map<String, Object> loadXml(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return flattenXml(parseXml(input, path.toString()));
        }
    }

    static Map<String, Object> loadXml(InputStream input) throws IOException {
        return flattenXml(parseXml(input, "resource"));
    }

    static Map<String, Object> loadXmlTree(InputStream input, String location) throws IOException {
        Object root = elementValue(parseXml(input, location).getDocumentElement());
        if (root instanceof Map<?, ?> mapping) {
            return normalizeTreeMap(mapping, "XML configuration keys must be strings");
        }
        return Map.of();
    }

    private static Document parseXml(InputStream input, String location) throws IOException {
        try {
            return newXmlBuilder().parse(input);
        } catch (ParserConfigurationException | SAXException exception) {
            throw new IOException("Unable to parse XML configuration " + location, exception);
        }
    }

    static Map<String, Object> loadXml(String source) throws IOException {
        Objects.requireNonNull(source, "source");
        try {
            InputSource input = new InputSource(new StringReader(source));
            return flattenXml(newXmlBuilder().parse(input));
        } catch (ParserConfigurationException | SAXException exception) {
            throw new IOException("Unable to parse XML configuration string", exception);
        }
    }

    private static DocumentBuilder newXmlBuilder() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new DefaultHandler() {
            @Override
            public void error(SAXParseException exception) throws SAXException {
                throw exception;
            }

            @Override
            public void fatalError(SAXParseException exception) throws SAXException {
                throw exception;
            }
        });
        return builder;
    }

    private static Map<String, Object> flattenXml(Document document) {
        Map<String, Object> values = new LinkedHashMap<>();
        Object root = elementValue(document.getDocumentElement());
        if (root instanceof Map<?, ?> mapping) {
            flatten(mapping, new ArrayList<>(), values);
        }
        return values;
    }

    private static void flattenYaml(Object node, List<String> path, Map<String, Object> values) {
        if (node instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) {
                    throw new IllegalArgumentException("YAML configuration keys must be strings");
                }
                path.add(key);
                flattenYaml(entry.getValue(), path, values);
                path.removeLast();
            }
        } else if (node instanceof List<?> items && !path.isEmpty()) {
            values.put(String.join(".", path), items);
        } else if (node instanceof List<?>) {
            throw new IllegalArgumentException("YAML configuration root must be a mapping");
        } else if (!path.isEmpty()) {
            values.put(String.join(".", path), node);
        } else if (node != null) {
            throw new IllegalArgumentException("YAML configuration root must be a mapping");
        }
    }

    private static Object elementValue(Element element) {
        List<Element> children = childElements(element);
        if (children.isEmpty()) {
            return element.getTextContent().trim();
        }

        Map<String, List<Element>> grouped = new LinkedHashMap<>();
        for (Element child : children) {
            grouped.computeIfAbsent(elementName(child), ignored -> new ArrayList<>()).add(child);
        }
        if (grouped.size() == 1) {
            Map.Entry<String, List<Element>> entry = grouped.entrySet().iterator().next();
            if (entry.getValue().size() > 1 || isCollectionWrapper(elementName(element), entry.getKey())) {
                return entry.getValue().stream().map(StructuredConfigurationLoader::elementValue).toList();
            }
        }

        Map<String, Object> values = new LinkedHashMap<>();
        grouped.forEach((name, elements) -> {
            if (elements.size() > 1) {
                values.put(name, elements.stream().map(StructuredConfigurationLoader::elementValue).toList());
            } else {
                values.put(name, elementValue(elements.getFirst()));
            }
        });
        return values;
    }

    private static boolean isCollectionWrapper(String parent, String child) {
        return parent.equals(child + "s")
                || parent.equals(child + "es")
                || (parent.endsWith("ies") && child.equals(parent.substring(0, parent.length() - 3) + "y"));
    }

    private static void flatten(Object node, List<String> path, Map<String, Object> values) {
        if (node instanceof Map<?, ?> mapping) {
            mapping.forEach((key, value) -> {
                path.add((String) key);
                flatten(value, path, values);
                path.removeLast();
            });
        } else if (!path.isEmpty()) {
            values.put(String.join(".", path), node);
        }
    }

    private static List<Element> childElements(Element element) {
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

    private static Map<String, Object> normalizeTreeMap(Map<?, ?> mapping, String nonStringKeyMessage) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : mapping.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new IllegalArgumentException(nonStringKeyMessage);
            }
            result.put(key, normalizeTreeValue(entry.getValue(), nonStringKeyMessage));
        }
        return result;
    }

    private static Object normalizeTreeValue(Object value, String nonStringKeyMessage) {
        if (value instanceof TomlTable table) {
            return normalizeTreeMap(table.toMap(), nonStringKeyMessage);
        }
        if (value instanceof TomlArray array) {
            return normalizeTreeValue(array.toList(), nonStringKeyMessage);
        }
        if (value instanceof Map<?, ?> nestedMap) {
            return normalizeTreeMap(nestedMap, nonStringKeyMessage);
        }
        if (value instanceof List<?> items) {
            List<Object> normalized = new ArrayList<>(items.size());
            for (Object item : items) {
                normalized.add(normalizeTreeValue(item, nonStringKeyMessage));
            }
            return normalized;
        }
        return value;
    }

    private static String elementName(Element element) {
        return element.getLocalName() == null ? element.getTagName() : element.getLocalName();
    }
}
