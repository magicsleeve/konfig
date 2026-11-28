package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.TemplateCollection;
import io.github.emuggie.konfig.schema.TemplateNode;
import io.github.emuggie.konfig.schema.TemplateObject;
import io.github.emuggie.konfig.schema.TemplateScalar;
import io.github.emuggie.konfig.schema.TemplateScalarType;
import io.github.emuggie.konfig.schema.TemplateSchema;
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
import java.util.Set;
import java.util.function.UnaryOperator;

final class TemplateSchemaParser {

    private TemplateSchemaParser() {
    }

    static TemplateSchema parse(Konfig.ValueObject<?> data, ClassLoader loader) throws IOException {
        if (data.templatePaths().isEmpty()) {
            return TemplateSchema.EMPTY;
        }
        TemplateObject merged = new TemplateObject(Map.of());
        Map<String, Set<String>> sourceFormats = new LinkedHashMap<>();
        Map<String, String> firstTemplateByKey = new LinkedHashMap<>();
        List<String> duplicateKeys = new ArrayList<>();
        for (String path : data.templatePaths()) {
            try (InputStream input = openTemplate(loader, path)) {
                TemplateObject parsed = parseSingle(path, input, data);
                merged = mergeObjects(merged, parsed);
                collectSourceFormats(parsed, "", sourceFormat(path), sourceFormats);
                collectDuplicateKeys(parsed, "", path, firstTemplateByKey, duplicateKeys);
            }
        }
        return new TemplateSchema(merged, sourceFormats, duplicateKeys);
    }

    private static void collectDuplicateKeys(
            TemplateNode node,
            String path,
            String templatePath,
            Map<String, String> firstTemplateByKey,
            List<String> duplicateKeys) {
        if (node instanceof TemplateObject object) {
            object.fields().forEach((name, child) -> collectDuplicateKeys(
                    child,
                    path.isEmpty() ? name : path + "." + name,
                    templatePath,
                    firstTemplateByKey,
                    duplicateKeys));
            return;
        }
        String firstTemplate = firstTemplateByKey.putIfAbsent(path, templatePath);
        if (firstTemplate != null) {
            duplicateKeys.add("Key '" + path + "' appears in both '" + firstTemplate + "' and '"
                    + templatePath + "'");
        }
        if (node instanceof TemplateCollection collection) {
            collectDuplicateKeys(
                    collection.element(), path + "[]", templatePath, firstTemplateByKey, duplicateKeys);
        }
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

    private static void collectSourceFormats(
            TemplateNode node, String path, String format, Map<String, Set<String>> formatsByPath) {
        if (node instanceof TemplateObject object) {
            object.fields().forEach((name, child) -> collectSourceFormats(
                    child, path.isEmpty() ? name : path + "." + name, format, formatsByPath));
        } else if (node instanceof TemplateCollection collection) {
            formatsByPath.computeIfAbsent(path, ignored -> new java.util.LinkedHashSet<>()).add(format);
            collectSourceFormats(collection.element(), path + "[]", format, formatsByPath);
        } else {
            formatsByPath.computeIfAbsent(path, ignored -> new java.util.LinkedHashSet<>()).add(format);
        }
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

    private static TemplateObject parseSingle(String path, InputStream input, Konfig.ValueObject<?> data)
            throws IOException {
        String fileName = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".yaml") || fileName.endsWith(".yml")) {
            return toObject(StructuredConfigurationLoader.loadYamlTree(input),
                    data.yamlConfiguration()::toPropertyName, false);
        }
        if (fileName.endsWith(".json")) {
            return toObject(StructuredConfigurationLoader.loadJsonTree(input),
                    data.jsonConfiguration()::toPropertyName, false);
        }
        if (fileName.endsWith(".toml")) {
            return toObject(StructuredConfigurationLoader.loadTomlTree(input),
                    data.tomlConfiguration()::toPropertyName, true);
        }
        if (fileName.endsWith(".xml")) {
            return toObject(StructuredConfigurationLoader.loadXmlTree(input, path),
                    data.xmlConfiguration()::toPropertyName, true);
        }
        if (fileName.endsWith(".env")) {
            return toObject(loadEnvironmentTree(path, input, data), UnaryOperator.identity(), true);
        }
        if (fileName.endsWith(".properties")) {
            return toObject(loadPropertiesTree(input, data), UnaryOperator.identity(), true);
        }
        throw new IllegalArgumentException("Unsupported template format for " + path);
    }

    private static Map<String, Object> loadPropertiesTree(InputStream input, Konfig.ValueObject<?> data)
            throws IOException {
        Properties loaded = new Properties();
        loaded.load(input);
        Map<String, Object> root = new LinkedHashMap<>();
        for (String rawName : loaded.stringPropertyNames()) {
            String propertyName = data.propertiesConfiguration().toPropertyName(rawName);
            putTreeSegment(root, propertyName.split("\\.", -1), 0, loaded.getProperty(rawName));
        }
        return root;
    }

    private static Map<String, Object> loadEnvironmentTree(
            String path, InputStream input, Konfig.ValueObject<?> data) throws IOException {
        Map<String, Object> root = new LinkedHashMap<>();
        List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        String delimiter = data.systemEnvConfiguration().delimiter();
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
            String propertyName = data.systemEnvConfiguration().toPropertyName(environmentName);
            if (!delimiter.isEmpty()) {
                propertyName = propertyName.replace(delimiter, ".");
            }
            if (propertyName.isBlank()) {
                throw invalidEnvironmentEntry(path, index, "environment variable name resolves to an empty path");
            }
            String value = parseEnvironmentValue(line.substring(separator + 1), path, index);
            putTreeSegment(root, propertyName.split("\\.", -1), 0, value);
        }
        return root;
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
    private static void putTreeSegment(Map<String, Object> target, String[] segments, int index, Object value) {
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
            fields.merge(convertedKey, node, TemplateSchemaParser::mergeNodes);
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
                element = mergeNodes(element, toNode(items.get(i), keyConverter, parseTextScalars));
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
        if (value instanceof Long) {
            return new TemplateScalar(TemplateScalarType.LONG, value);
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

    private static TemplateObject mergeObjects(TemplateObject first, TemplateObject second) {
        Map<String, TemplateNode> merged = new LinkedHashMap<>(first.fields());
        second.fields().forEach((key, value) -> merged.merge(key, value, TemplateSchemaParser::mergeNodes));
        return new TemplateObject(merged);
    }

    private static TemplateNode mergeNodes(TemplateNode existing, TemplateNode incoming) {
        if (existing instanceof TemplateObject existingObject && incoming instanceof TemplateObject incomingObject) {
            return mergeObjects(existingObject, incomingObject);
        }
        if (existing instanceof TemplateCollection existingCollection
                && incoming instanceof TemplateCollection incomingCollection) {
            return new TemplateCollection(mergeNodes(existingCollection.element(), incomingCollection.element()));
        }
        if (incoming instanceof TemplateScalar incomingScalar
                && incomingScalar.type() == TemplateScalarType.UNKNOWN) {
            return existing;
        }
        return incoming;
    }
}
