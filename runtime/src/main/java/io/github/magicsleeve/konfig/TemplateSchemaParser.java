package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.schema.TemplateCollection;
import io.github.magicsleeve.konfig.schema.TemplateDocument;
import io.github.magicsleeve.konfig.schema.TemplateMap;
import io.github.magicsleeve.konfig.schema.TemplateNode;
import io.github.magicsleeve.konfig.schema.TemplateObject;
import io.github.magicsleeve.konfig.schema.TemplateScalar;
import io.github.magicsleeve.konfig.schema.TemplateSchema;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TemplateSchemaParser {

    static final String ENV = "ENV";
    static final List<String> FORMATS = List.of("YAML", "JSON", "TOML", "XML", "PROPERTIES");

    private static final Pattern MAP_TYPE = Pattern.compile("Map\\s*<\\s*String\\s*,\\s*(.+)>\\s*(\\?)?");
    private static final Pattern SCALAR_TYPE = Pattern.compile("(\\w+)\\s*(?:\\((.*)\\))?\\s*(\\?)?", Pattern.DOTALL);

    private TemplateSchemaParser() {
    }

    static TemplateSchema parse(KonfigLoader<?> data, ClassLoader loader) throws IOException {
        if (data.templatePaths().isEmpty()) {
            return TemplateSchema.EMPTY;
        }
        Map<String, TemplateObject> formatRoots = new LinkedHashMap<>();
        Map<String, TemplateScalar> environmentVariables = new LinkedHashMap<>();
        Map<String, Map<String, List<String>>> declarations = new LinkedHashMap<>();
        List<TemplateDocument> documents = new ArrayList<>();
        for (String path : data.templatePaths()) {
            byte[] content;
            try (InputStream input = openTemplate(loader, path)) {
                content = input.readAllBytes();
            }
            String format = sourceFormat(path);
            if (ENV.equals(format)) {
                for (Map.Entry<String, String> entry
                        : parseEnvironmentEntries(path, new ByteArrayInputStream(content)).entrySet()) {
                    String name = entry.getKey();
                    declare(declarations, ENV, name, path);
                    environmentVariables.put(name, scalar(entry.getValue(), name, path));
                }
                continue;
            }
            Object root = templateRoot(path, format, content, data);
            documents.add(new TemplateDocument(path, format, root));
            TemplateObject parsed = parseStructured(format, root, path);
            collectValueKeys(parsed, "", key -> declare(declarations, format, key, path));
            TemplateObject existing = formatRoots.get(format);
            formatRoots.put(format, existing == null ? parsed : mergeObjects(format, "", existing, parsed));
        }
        checkCrossFormatKeys(formatRoots, declarations);
        return new TemplateSchema(formatRoots, environmentVariables, declarations, documents);
    }

    static List<String> groupFormats(TemplateSchema schema) {
        List<String> formats = new ArrayList<>();
        for (String format : FORMATS) {
            TemplateObject root = schema.formatRoots().get(format);
            if (root != null && !root.fields().isEmpty()) {
                formats.add(format);
            }
        }
        if (!schema.environmentVariables().isEmpty()) {
            formats.add(ENV);
        }
        return formats;
    }

    static String groupName(String format) {
        return format.toLowerCase(Locale.ROOT);
    }

    private static void declare(
            Map<String, Map<String, List<String>>> declarations, String format, String key, String templatePath) {
        List<String> templates = declarations.computeIfAbsent(format, ignored -> new LinkedHashMap<>())
                .computeIfAbsent(key, ignored -> new ArrayList<>());
        templates.add(templatePath);
        if (templates.size() > 1) {
            throw new IllegalArgumentException("Template key '" + key + "' is declared more than once in "
                    + format + " templates " + templates);
        }
    }

    private static void checkCrossFormatKeys(
            Map<String, TemplateObject> formatRoots, Map<String, Map<String, List<String>>> declarations) {
        declarations.forEach((format, keys) -> {
            if (ENV.equals(format)) {
                return;
            }
            keys.forEach((key, templates) -> formatRoots.forEach((otherFormat, otherRoot) -> {
                if (!otherFormat.equals(format) && occupies(otherRoot, key)) {
                    throw new IllegalArgumentException("Template key '" + key + "' is declared by both "
                            + format + " " + templates + " and " + otherFormat + " templates");
                }
            }));
        });
    }

    private static boolean occupies(TemplateObject root, String key) {
        TemplateNode node = root;
        for (String segment : key.split("\\.", -1)) {
            if (!(node instanceof TemplateObject object) || !object.fields().containsKey(segment)) {
                return false;
            }
            node = object.fields().get(segment);
        }
        return true;
    }

    static void collectValueKeys(TemplateNode node, String path, java.util.function.Consumer<String> consumer) {
        if (node instanceof TemplateObject object) {
            object.fields().forEach((name, child) ->
                    collectValueKeys(child, path.isEmpty() ? name : path + "." + name, consumer));
            return;
        }
        consumer.accept(path);
    }

    @SuppressWarnings("unchecked")
    private static TemplateObject parseStructured(String format, Object root, String path) {
        Map<String, Object> tree;
        if ("PROPERTIES".equals(format)) {
            tree = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : ((Map<String, String>) root).entrySet()) {
                putTreeSegment(tree, entry.getKey().split("\\.", -1), 0, entry.getValue());
            }
        } else {
            tree = StructuredConfigurationLoader.treeMap(root, format);
        }
        return object(tree, "", path);
    }

    private static TemplateObject object(Map<String, Object> raw, String keyPath, String templatePath) {
        Map<String, TemplateNode> fields = new LinkedHashMap<>();
        raw.forEach((key, value) -> fields.put(key, node(value, join(keyPath, key), templatePath)));
        return new TemplateObject(fields);
    }

    @SuppressWarnings("unchecked")
    private static TemplateNode node(Object value, String keyPath, String templatePath) {
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey(TemplateMap.KEY)) {
                if (map.size() != 1) {
                    throw invalid(keyPath, templatePath, TemplateMap.KEY + " must be the only key of a map declaration");
                }
                return new TemplateMap(node(map.get(TemplateMap.KEY), join(keyPath, TemplateMap.KEY), templatePath));
            }
            return object((Map<String, Object>) map, keyPath, templatePath);
        }
        if (value instanceof List<?> items) {
            if (items.size() != 1) {
                throw invalid(keyPath, templatePath, "a collection must declare exactly one element type");
            }
            return new TemplateCollection(node(items.getFirst(), keyPath + "[]", templatePath));
        }
        if (value instanceof String text) {
            return type(text.trim(), keyPath, templatePath);
        }
        throw invalid(keyPath, templatePath, "expected a type name but found "
                + (value == null ? "null" : "the literal " + value));
    }

    private static TemplateNode type(String text, String keyPath, String templatePath) {
        Matcher map = MAP_TYPE.matcher(text);
        if (map.matches()) {
            return new TemplateMap(type(map.group(1).trim(), join(keyPath, TemplateMap.KEY), templatePath),
                    map.group(2) != null);
        }
        if (text.startsWith("Map")) {
            throw invalid(keyPath, templatePath, "a Map type cannot declare a default value; use Map<String, T> or "
                    + "Map<String, T>?");
        }
        return scalar(text, keyPath, templatePath);
    }

    private static TemplateScalar scalar(String text, String keyPath, String templatePath) {
        Matcher matcher = SCALAR_TYPE.matcher(text);
        if (!matcher.matches() || !TemplateScalar.isTypeName(matcher.group(1))) {
            throw invalid(keyPath, templatePath, "expected a type name but found '" + text + "'; use one of "
                    + TemplateScalar.names() + " with an optional (default) or ?, or Map<String, T>");
        }
        try {
            return new TemplateScalar(matcher.group(1), matcher.group(3) != null, matcher.group(2));
        } catch (IllegalArgumentException exception) {
            throw invalid(keyPath, templatePath, exception.getMessage());
        }
    }

    private static IllegalArgumentException invalid(String keyPath, String templatePath, String reason) {
        return new IllegalArgumentException("Invalid template " + templatePath + " at '" + keyPath + "': " + reason);
    }

    private static String join(String path, String segment) {
        return path.isEmpty() ? segment : path + "." + segment;
    }

    private static TemplateObject mergeObjects(String format, String path, TemplateObject first, TemplateObject second) {
        Map<String, TemplateNode> merged = new LinkedHashMap<>(first.fields());
        second.fields().forEach((key, value) -> {
            String childPath = join(path, key);
            TemplateNode existing = merged.get(key);
            if (existing == null) {
                merged.put(key, value);
            } else if (existing instanceof TemplateObject existingObject && value instanceof TemplateObject object) {
                merged.put(key, mergeObjects(format, childPath, existingObject, object));
            } else {
                throw new IllegalArgumentException("Template key '" + childPath + "' is declared more than once in "
                        + format + " templates");
            }
        });
        return new TemplateObject(merged);
    }

    private static Object templateRoot(String path, String format, byte[] content, KonfigLoader<?> data)
            throws IOException {
        if (!"PROPERTIES".equals(format)) {
            return StructuredConfigurationLoader.templateRoot(format, content, path);
        }
        Properties loaded = new Properties();
        loaded.load(new ByteArrayInputStream(content));
        String delimiter = data.settings().propertiesDelimiter();
        Map<String, String> normalized = new LinkedHashMap<>();
        for (String rawName : loaded.stringPropertyNames()) {
            normalized.put(normalizePropertyName(rawName, delimiter), loaded.getProperty(rawName));
        }
        return normalized;
    }

    static String normalizePropertyName(String rawName, String delimiter) {
        return delimiter.isEmpty() || ".".equals(delimiter) ? rawName : rawName.replace(delimiter, ".");
    }

    private static String sourceFormat(String path) {
        String fileName = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".yaml") || fileName.endsWith(".yml")) {
            return "YAML";
        }
        if (fileName.endsWith(".json")) {
            return "JSON";
        }
        if (fileName.endsWith(".toml")) {
            return "TOML";
        }
        if (fileName.endsWith(".xml")) {
            return "XML";
        }
        if (fileName.endsWith(".properties")) {
            return "PROPERTIES";
        }
        if (fileName.endsWith(".env")) {
            return "ENV";
        }
        throw new IllegalArgumentException("Unsupported template format for " + path);
    }

    private static InputStream openTemplate(ClassLoader loader, String path) throws IOException {
        InputStream input = loader == null
                ? ClassLoader.getSystemResourceAsStream(path)
                : loader.getResourceAsStream(path);
        if (input == null) {
            throw new FileNotFoundException("Template not found on classpath: " + path);
        }
        return input;
    }

    static Map<String, String> parseEnvironmentEntries(String path, InputStream input) throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int separator = line.indexOf('=');
            if (separator <= 0) {
                throw invalidEnvironmentEntry(path, index, "expected KEY=value");
            }
            String environmentName = line.substring(0, separator).trim();
            if (environmentName.isEmpty() || environmentName.chars().anyMatch(Character::isWhitespace)) {
                throw invalidEnvironmentEntry(path, index, "invalid environment variable name");
            }
            entries.put(environmentName, parseEnvironmentValue(line.substring(separator + 1), path, index));
        }
        return entries;
    }

    private static String parseEnvironmentValue(String rawValue, String path, int lineIndex) throws IOException {
        String value = rawValue.trim();
        if (value.isEmpty()) {
            return value;
        }
        char quote = value.charAt(0);
        if (quote == '"' || quote == '\'') {
            int closingQuote = value.indexOf(quote, 1);
            if (closingQuote < 0) {
                throw invalidEnvironmentEntry(path, lineIndex, "unterminated quoted value");
            }
            String trailing = value.substring(closingQuote + 1).trim();
            if (!trailing.isEmpty() && !trailing.startsWith("#")) {
                throw invalidEnvironmentEntry(path, lineIndex, "unexpected text after quoted value");
            }
            return value.substring(1, closingQuote);
        }
        int commentIndex = value.indexOf(" #");
        return (commentIndex < 0 ? value : value.substring(0, commentIndex)).trim();
    }

    private static IOException invalidEnvironmentEntry(String path, int lineIndex, String reason) {
        return new IOException("Invalid .env entry at " + path + ":" + (lineIndex + 1) + ": " + reason);
    }

    @SuppressWarnings("unchecked")
    static void putTreeSegment(Map<String, Object> target, String[] segments, int index, Object value) {
        String segment = segments[index];
        if (index == segments.length - 1) {
            target.put(segment, value);
            return;
        }
        String nextSegment = segments[index + 1];
        if (isIndex(nextSegment)) {
            int listIndex = Integer.parseInt(nextSegment);
            List<Object> list = (List<Object>) target.computeIfAbsent(segment, ignored -> new ArrayList<>());
            while (list.size() <= listIndex) {
                list.add(null);
            }
            if (index + 1 == segments.length - 1) {
                list.set(listIndex, value);
                return;
            }
            Object existing = list.get(listIndex);
            Map<String, Object> itemMap;
            if (existing instanceof Map<?, ?> map) {
                itemMap = (Map<String, Object>) map;
            } else {
                itemMap = new LinkedHashMap<>();
                list.set(listIndex, itemMap);
            }
            putTreeSegment(itemMap, segments, index + 2, value);
            return;
        }
        Map<String, Object> child = (Map<String, Object>) target.computeIfAbsent(segment, ignored -> new LinkedHashMap<>());
        putTreeSegment(child, segments, index + 1, value);
    }

    private static boolean isIndex(String segment) {
        return !segment.isEmpty() && segment.chars().allMatch(Character::isDigit);
    }
}
