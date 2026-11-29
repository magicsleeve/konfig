package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.NumericNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.databind.node.ValueNode;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.github.emuggie.konfig.deserializer.JsonDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.XmlDefaultDeserializer;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

final class StructuredConfigurationLoader {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final ObjectMapper YAML_MAPPER = new YAMLMapper();
    private static final ObjectMapper TOML_MAPPER = new TomlMapper();
    private static final JsonNodeFactory DISTINCT_NODES = new DistinctNodeFactory();

    record SourceDocument(Object root, Map<String, Object> values) {
    }

    @FunctionalInterface
    interface StreamParser {
        SourceDocument parse(InputStream input) throws IOException;
    }

    private StructuredConfigurationLoader() {
    }

    static SourceDocument read(Path path, StreamParser parser) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return parser.parse(input);
        }
    }

    static SourceDocument yaml(InputStream input) throws IOException {
        return treeDocument(readTree(YAML_MAPPER, input), "YAML");
    }

    static SourceDocument yaml(String source) throws IOException {
        return treeDocument(readTree(YAML_MAPPER, Objects.requireNonNull(source, "source")), "YAML");
    }

    static SourceDocument json(InputStream input) throws IOException {
        return treeDocument(readTree(JSON_MAPPER, input), "JSON");
    }

    static SourceDocument json(String source) throws IOException {
        return treeDocument(readTree(JSON_MAPPER, Objects.requireNonNull(source, "source")), "JSON");
    }

    static SourceDocument toml(InputStream input) throws IOException {
        return treeDocument(readTree(TOML_MAPPER, input), "TOML");
    }

    static SourceDocument toml(String source) throws IOException {
        return treeDocument(readTree(TOML_MAPPER, Objects.requireNonNull(source, "source")), "TOML");
    }

    static SourceDocument xml(InputStream input) throws IOException {
        return xmlDocument(parseXml(new InputSource(input), "resource"));
    }

    static SourceDocument xml(String source) throws IOException {
        return xmlDocument(parseXml(new InputSource(new StringReader(Objects.requireNonNull(source, "source"))),
                "string"));
    }

    static Object templateRoot(String format, byte[] content, String location) throws IOException {
        return switch (format) {
            case "JSON" -> distinctTree(JSON_MAPPER, content);
            case "YAML" -> distinctTree(YAML_MAPPER, content);
            case "TOML" -> distinctTree(TOML_MAPPER, content);
            case "XML" -> parseXml(new InputSource(new java.io.ByteArrayInputStream(content)), location)
                    .getDocumentElement();
            default -> throw new IllegalArgumentException("Unsupported template format " + format);
        };
    }

    static Map<String, Object> treeMap(Object root, String format) {
        if (root instanceof JsonNode node) {
            return treeMap(node, format);
        }
        Object deserialized = XmlDefaultDeserializer.INSTANCE.deserialize((Element) root);
        return deserialized instanceof Map<?, ?> mapping
                ? normalizeTreeMap(mapping, "XML configuration keys must be strings")
                : Map.of();
    }

    private static JsonNode distinctTree(ObjectMapper mapper, byte[] content) throws IOException {
        JsonNode node = mapper.reader().with(DISTINCT_NODES).readTree(content);
        return node == null || node.isMissingNode() || node.isNull() ? DISTINCT_NODES.objectNode() : node;
    }

    static Map<String, Object> loadYamlTree(InputStream input) throws IOException {
        return treeMap(readTree(YAML_MAPPER, input), "YAML");
    }

    static Map<String, Object> loadJsonTree(InputStream input) throws IOException {
        return treeMap(readTree(JSON_MAPPER, input), "JSON");
    }

    static Map<String, Object> loadTomlTree(InputStream input) throws IOException {
        return treeMap(readTree(TOML_MAPPER, input), "TOML");
    }

    static Map<String, Object> loadXmlTree(InputStream input, String location) throws IOException {
        Object root = XmlDefaultDeserializer.INSTANCE.deserialize(
                parseXml(new InputSource(input), location).getDocumentElement());
        if (root instanceof Map<?, ?> mapping) {
            return normalizeTreeMap(mapping, "XML configuration keys must be strings");
        }
        return Map.of();
    }

    private static JsonNode readTree(ObjectMapper mapper, InputStream input) throws IOException {
        JsonNode node = mapper.readTree(input);
        return node == null || node.isMissingNode() || node.isNull() ? mapper.createObjectNode() : node;
    }

    private static JsonNode readTree(ObjectMapper mapper, String source) throws IOException {
        JsonNode node = mapper.readTree(source);
        return node == null || node.isMissingNode() || node.isNull() ? mapper.createObjectNode() : node;
    }

    private static SourceDocument treeDocument(JsonNode node, String format) {
        Map<String, Object> values = new LinkedHashMap<>();
        flatten(treeMap(node, format), new ArrayList<>(), values);
        return new SourceDocument(node, values);
    }

    private static Map<String, Object> treeMap(JsonNode node, String format) {
        if (!node.isObject()) {
            throw new IllegalArgumentException(format + " configuration root must be an object");
        }
        return rootMap(JsonDefaultDeserializer.INSTANCE.deserialize(node), format + " configuration root must be an object",
                format + " configuration keys must be strings");
    }

    private static SourceDocument xmlDocument(Document document) {
        Element root = document.getDocumentElement();
        Map<String, Object> values = new LinkedHashMap<>();
        if (XmlDefaultDeserializer.INSTANCE.deserialize(root) instanceof Map<?, ?> mapping) {
            flatten(mapping, new ArrayList<>(), values);
        }
        return new SourceDocument(root, values);
    }

    private static Map<String, Object> rootMap(Object document, String rootMessage, String keyMessage) {
        if (!(document instanceof Map<?, ?> mapping)) {
            throw new IllegalArgumentException(rootMessage);
        }
        return normalizeTreeMap(mapping, keyMessage);
    }

    private static Document parseXml(InputSource input, String location) throws IOException {
        try {
            return newXmlBuilder().parse(input);
        } catch (ParserConfigurationException | SAXException exception) {
            throw new IOException("Unable to parse XML configuration " + location, exception);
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

    private static final class DistinctNodeFactory extends JsonNodeFactory {

        @Override
        public BooleanNode booleanNode(boolean value) {
            return new BooleanNode(value) {
            };
        }

        @Override
        public NullNode nullNode() {
            return new NullNode() {
            };
        }

        @Override
        public NumericNode numberNode(int value) {
            return new IntNode(value);
        }

        @Override
        public ValueNode numberNode(Integer value) {
            return value == null ? nullNode() : new IntNode(value);
        }

        @Override
        public TextNode textNode(String text) {
            return text == null ? null : new TextNode(text);
        }
    }
}
