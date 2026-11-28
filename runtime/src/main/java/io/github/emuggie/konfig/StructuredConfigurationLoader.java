package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.emuggie.konfig.deserializer.JsonDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.TomlDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.XmlDefaultDeserializer;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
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
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

final class StructuredConfigurationLoader {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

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

    static SourceDocument yaml(InputStream input) {
        return yamlDocument(newYaml().load(input));
    }

    static SourceDocument yaml(String source) {
        return yamlDocument(newYaml().load(Objects.requireNonNull(source, "source")));
    }

    static SourceDocument json(InputStream input) throws IOException {
        return jsonDocument(JSON_MAPPER.readTree(input));
    }

    static SourceDocument json(String source) throws IOException {
        return jsonDocument(JSON_MAPPER.readTree(Objects.requireNonNull(source, "source")));
    }

    static SourceDocument toml(InputStream input) throws IOException {
        return tomlDocument(parseToml(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
    }

    static SourceDocument toml(String source) throws IOException {
        return tomlDocument(parseToml(Objects.requireNonNull(source, "source")));
    }

    static SourceDocument xml(InputStream input) throws IOException {
        return xmlDocument(parseXml(new InputSource(input), "resource"));
    }

    static SourceDocument xml(String source) throws IOException {
        return xmlDocument(parseXml(new InputSource(new StringReader(Objects.requireNonNull(source, "source"))),
                "string"));
    }

    static Map<String, Object> loadYamlTree(InputStream input) {
        Object document = newYaml().load(input);
        if (document == null) {
            return Map.of();
        }
        return rootMap(document, "YAML configuration root must be a mapping", "YAML configuration keys must be strings");
    }

    static Map<String, Object> loadJsonTree(InputStream input) throws IOException {
        Object document = JSON_MAPPER.readValue(input, Object.class);
        return rootMap(document, "JSON configuration root must be an object", "JSON configuration keys must be strings");
    }

    static Map<String, Object> loadTomlTree(InputStream input) throws IOException {
        return tomlTree(parseToml(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
    }

    static Map<String, Object> loadXmlTree(InputStream input, String location) throws IOException {
        Object root = XmlDefaultDeserializer.INSTANCE.deserialize(
                parseXml(new InputSource(input), location).getDocumentElement());
        if (root instanceof Map<?, ?> mapping) {
            return normalizeTreeMap(mapping, "XML configuration keys must be strings");
        }
        return Map.of();
    }

    private static SourceDocument yamlDocument(Object document) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (document != null) {
            flatten(rootMap(document, "YAML configuration root must be a mapping",
                    "YAML configuration keys must be strings"), new ArrayList<>(), values);
        }
        return new SourceDocument(document == null ? Map.of() : document, values);
    }

    private static SourceDocument jsonDocument(JsonNode node) {
        Object document = JsonDefaultDeserializer.INSTANCE.deserialize(node);
        Map<String, Object> values = new LinkedHashMap<>();
        flatten(rootMap(document, "JSON configuration root must be an object", "JSON configuration keys must be strings"),
                new ArrayList<>(), values);
        return new SourceDocument(node, values);
    }

    private static SourceDocument tomlDocument(TomlParseResult result) {
        Map<String, Object> values = new LinkedHashMap<>();
        flatten(tomlTree(result), new ArrayList<>(), values);
        return new SourceDocument(result, values);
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

    private static Yaml newYaml() {
        return new Yaml(new SafeConstructor(new LoaderOptions()));
    }

    private static TomlParseResult parseToml(String source) throws IOException {
        TomlParseResult result = Toml.parse(source);
        if (result.hasErrors()) {
            throw new IOException("Unable to parse TOML configuration: " + result.errors());
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> tomlTree(TomlParseResult result) {
        return normalizeTreeMap((Map<String, Object>) TomlDefaultDeserializer.INSTANCE.deserialize(result),
                "TOML configuration keys must be strings");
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
}
