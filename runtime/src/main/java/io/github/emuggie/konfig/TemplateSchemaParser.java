package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.KeyOrigin;
import io.github.emuggie.konfig.schema.TemplateCollection;
import io.github.emuggie.konfig.schema.TemplateDocument;
import io.github.emuggie.konfig.schema.TemplateNode;
import io.github.emuggie.konfig.schema.TemplateObject;
import io.github.emuggie.konfig.schema.TemplateScalar;
import io.github.emuggie.konfig.schema.TemplateScalarType;
import io.github.emuggie.konfig.schema.TemplateSchema;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.function.UnaryOperator;

final class TemplateSchemaParser {

    static final String ENV = "ENV";

    private TemplateSchemaParser() {
    }

    static TemplateSchema parse(KonfigLoader<?> data, ClassLoader loader) throws IOException {
        if (data.templatePaths().isEmpty()) {
            return TemplateSchema.EMPTY;
        }
        TemplateObject generation = new TemplateObject(Map.of());
        Map<String, TemplateObject> formatRoots = new LinkedHashMap<>();
        Map<String, TemplateScalar> environmentVariables = new LinkedHashMap<>();
        Map<String, Map<String, List<String>>> declarations = new LinkedHashMap<>();
        Map<String, KeyOrigin> origins = new LinkedHashMap<>();
        Map<String, List<String>> generationTemplates = new LinkedHashMap<>();
        List<TemplateDocument> documents = new ArrayList<>();
        for (String path : data.templatePaths()) {
            byte[] content;
            try (InputStream input = openTemplate(loader, path)) {
                content = input.readAllBytes();
            }
            String format = sourceFormat(path);
            TemplateObject parsed;
            if (ENV.equals(format)) {
                KonfigSettings systemEnv = data.settings();
                Map<String, Object> tree = new LinkedHashMap<>();
                for (Map.Entry<String, String> entry
                        : parseEnvironmentEntries(path, new ByteArrayInputStream(content)).entrySet()) {
                    String name = entry.getKey();
                    environmentVariables.put(name, toScalar(entry.getValue(), true));
                    declare(declarations, ENV, name, path);
                    String propertyPath = environmentPropertyPath(systemEnv, name, path);
                    String[] segments = propertyPath.split("\\.", -1);
                    putTreeSegment(tree, segments, 0, entry.getValue());
                    recordEnvironmentOrigin(origins, systemEnv, segments, name);
                }
                parsed = toObject(tree, UnaryOperator.identity(), true);
            } else {
                Object root = templateRoot(path, format, content, data);
                documents.add(new TemplateDocument(path, format, root));
                parsed = parseStructured(format, root);
                formatRoots.merge(format, parsed, (first, second) -> mergeObjects("", first, second));
                collectValueKeys(parsed, "", key -> declare(declarations, format, key, path));
                collectValueKeys(parsed, "", key -> origins.putIfAbsent(key, new KeyOrigin(format, key)));
            }
            generation = mergeObjects("", generation, parsed);
            collectValueKeys(parsed, "", key -> {
                List<String> templates = generationTemplates.computeIfAbsent(key, ignored -> new ArrayList<>());
                if (!templates.contains(path)) {
                    templates.add(path);
                }
            });
        }
        Map<String, List<String>> duplicateKeys = new LinkedHashMap<>();
        generationTemplates.forEach((key, templates) -> {
            if (templates.size() > 1) {
                duplicateKeys.put(key, templates);
            }
        });
        return new TemplateSchema(
                generation, formatRoots, environmentVariables, declarations, origins, duplicateKeys, documents);
    }

    private static void declare(
            Map<String, Map<String, List<String>>> declarations, String format, String key, String templatePath) {
        List<String> templates = declarations.computeIfAbsent(format, ignored -> new LinkedHashMap<>())
                .computeIfAbsent(key, ignored -> new ArrayList<>());
        if (!templates.contains(templatePath)) {
            templates.add(templatePath);
        }
    }

    private static String environmentPropertyPath(KonfigSettings systemEnv, String name, String templatePath)
            throws IOException {
        String delimiter = systemEnv.environmentDelimiter();
        String lowerName = name.toLowerCase(Locale.ROOT);
        String propertyPath = delimiter.isEmpty() ? lowerName : lowerName.replace(delimiter, ".");
        if (propertyPath.isBlank()) {
            throw new IOException("Invalid .env entry at " + templatePath + ": environment variable name "
                    + name + " resolves to an empty path");
        }
        return propertyPath;
    }

    private static void recordEnvironmentOrigin(
            Map<String, KeyOrigin> origins, KonfigSettings systemEnv, String[] segments, String name) {
        for (int i = 0; i < segments.length; i++) {
            if (isIndex(segments[i]) && i > 0) {
                String collectionPath = String.join(".", java.util.Arrays.copyOfRange(segments, 0, i));
                origins.putIfAbsent(collectionPath, new KeyOrigin(ENV, systemEnv.toSystemEnvName(collectionPath)));
                return;
            }
        }
        origins.putIfAbsent(String.join(".", segments), new KeyOrigin(ENV, name));
    }

    private static void collectValueKeys(
            TemplateNode node, String path, java.util.function.Consumer<String> consumer) {
        if (node instanceof TemplateObject object) {
            object.fields().forEach((name, child) ->
                    collectValueKeys(child, path.isEmpty() ? name : path + "." + name, consumer));
            return;
        }
        consumer.accept(path);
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

    @SuppressWarnings("unchecked")
    private static TemplateObject parseStructured(String format, Object root) {
        return switch (format) {
            case "YAML", "JSON" -> toObject(StructuredConfigurationLoader.treeMap(root, format),
                    UnaryOperator.identity(), false);
            case "TOML", "XML" -> toObject(StructuredConfigurationLoader.treeMap(root, format),
                    UnaryOperator.identity(), true);
            case "PROPERTIES" -> {
                Map<String, Object> tree = new LinkedHashMap<>();
                ((Map<String, String>) root).forEach((name, value) ->
                        putTreeSegment(tree, name.split("\\.", -1), 0, value));
                yield toObject(tree, UnaryOperator.identity(), true);
            }
            default -> throw new IllegalArgumentException("Unsupported template format " + format);
        };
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

    static boolean containsTypeKeyword(Object value) {
        if (value instanceof String text) {
            return resolveKeywordType(text) != TemplateScalarType.STRING;
        }
        if (value instanceof List<?> items) {
            return items.stream().anyMatch(TemplateSchemaParser::containsTypeKeyword);
        }
        if (value instanceof Map<?, ?> mapping) {
            return mapping.values().stream().anyMatch(TemplateSchemaParser::containsTypeKeyword);
        }
        return false;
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

    private static TemplateObject toObject(
            Map<String, Object> raw, UnaryOperator<String> keyConverter, boolean parseTextScalars) {
        Map<String, TemplateNode> fields = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            String convertedKey = keyConverter.apply(entry.getKey());
            TemplateNode node = toNode(entry.getValue(), keyConverter, parseTextScalars);
            fields.merge(convertedKey, node, (existing, incoming) -> mergeNodes(convertedKey, existing, incoming));
        }
        return new TemplateObject(fields);
    }

    @SuppressWarnings("unchecked")
    private static TemplateNode toNode(
            Object value, UnaryOperator<String> keyConverter, boolean parseTextScalars) {
        if (value instanceof Map<?, ?> map) {
            return toObject((Map<String, Object>) map, keyConverter, parseTextScalars);
        }
        if (value instanceof List<?> items) {
            if (items.isEmpty()) {
                return new TemplateCollection(new TemplateScalar(TemplateScalarType.UNKNOWN, null));
            }
            TemplateNode element = toNode(items.getFirst(), keyConverter, parseTextScalars);
            for (int i = 1; i < items.size(); i++) {
                element = mergeNodes("[]", element, toNode(items.get(i), keyConverter, parseTextScalars));
            }
            return new TemplateCollection(element);
        }
        return toScalar(value, parseTextScalars);
    }

    private static TemplateScalar toScalar(Object value, boolean parseTextScalars) {
        if (value == null) {
            return new TemplateScalar(TemplateScalarType.UNKNOWN, null);
        }
        if (value instanceof Boolean) {
            return new TemplateScalar(TemplateScalarType.BOOLEAN, value);
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer) {
            return new TemplateScalar(TemplateScalarType.INT, value);
        }
        if (value instanceof Long longValue) {
            boolean fitsInt = longValue >= Integer.MIN_VALUE && longValue <= Integer.MAX_VALUE;
            return new TemplateScalar(fitsInt ? TemplateScalarType.INT : TemplateScalarType.LONG, value);
        }
        if (value instanceof Float || value instanceof Double) {
            return new TemplateScalar(TemplateScalarType.DOUBLE, value);
        }
        if (value instanceof BigInteger) {
            return new TemplateScalar(TemplateScalarType.BIG_INTEGER, value);
        }
        if (value instanceof BigDecimal) {
            return new TemplateScalar(TemplateScalarType.BIG_DECIMAL, value);
        }
        if (value instanceof Date) {
            return new TemplateScalar(TemplateScalarType.DATE_TIME, value);
        }
        String text = String.valueOf(value);
        TemplateScalarType keywordType = resolveKeywordType(text);
        if (keywordType != TemplateScalarType.STRING) {
            return new TemplateScalar(keywordType, value);
        }
        if (parseTextScalars) {
            return inferTextScalar(text);
        }
        return new TemplateScalar(TemplateScalarType.STRING, value);
    }

    private static TemplateScalar inferTextScalar(String text) {
        if ("true".equalsIgnoreCase(text) || "false".equalsIgnoreCase(text)) {
            return new TemplateScalar(TemplateScalarType.BOOLEAN, Boolean.parseBoolean(text));
        }
        try {
            return new TemplateScalar(TemplateScalarType.INT, Integer.parseInt(text));
        } catch (NumberFormatException ignored) {
        }
        try {
            return new TemplateScalar(TemplateScalarType.LONG, Long.parseLong(text));
        } catch (NumberFormatException ignored) {
        }
        try {
            return new TemplateScalar(TemplateScalarType.DOUBLE, Double.parseDouble(text));
        } catch (NumberFormatException ignored) {
        }
        return new TemplateScalar(TemplateScalarType.STRING, text);
    }

    private static TemplateScalarType resolveKeywordType(String text) {
        return switch (text) {
            case "DateTime" -> TemplateScalarType.DATE_TIME;
            case "Date" -> TemplateScalarType.DATE;
            case "Time" -> TemplateScalarType.TIME;
            case "Instant" -> TemplateScalarType.INSTANT;
            default -> TemplateScalarType.STRING;
        };
    }

    private static TemplateObject mergeObjects(String path, TemplateObject first, TemplateObject second) {
        Map<String, TemplateNode> merged = new LinkedHashMap<>(first.fields());
        second.fields().forEach((key, value) -> {
            String childPath = path.isEmpty() ? key : path + "." + key;
            merged.merge(key, value, (existing, incoming) -> mergeNodes(childPath, existing, incoming));
        });
        return new TemplateObject(merged);
    }

    private static TemplateNode mergeNodes(String path, TemplateNode existing, TemplateNode incoming) {
        if (existing instanceof TemplateObject existingObject && incoming instanceof TemplateObject incomingObject) {
            return mergeObjects(path, existingObject, incomingObject);
        }
        if (existing instanceof TemplateCollection existingCollection
                && incoming instanceof TemplateCollection incomingCollection) {
            return new TemplateCollection(
                    mergeNodes(path + "[]", existingCollection.element(), incomingCollection.element()));
        }
        if (isUnknown(incoming)) {
            return existing;
        }
        if (isUnknown(existing)) {
            return incoming;
        }
        if (existing instanceof TemplateObject || incoming instanceof TemplateObject) {
            throw new IllegalArgumentException(
                    "Template key '" + path + "' is declared as both an object and a value");
        }
        return incoming;
    }

    private static boolean isUnknown(TemplateNode node) {
        return node instanceof TemplateScalar scalar && scalar.type() == TemplateScalarType.UNKNOWN;
    }
}
