package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.TemplateCollection;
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
        Map<String, TemplateObject> formatRoots = new LinkedHashMap<>();
        Map<String, TemplateObject> rawFormatRoots = new LinkedHashMap<>();
        Map<String, TemplateScalar> environmentVariables = new LinkedHashMap<>();
        Map<String, Set<String>> sourceFormats = new LinkedHashMap<>();
        Map<String, List<String>> templatesByKey = new LinkedHashMap<>();
        for (String path : data.templatePaths()) {
            byte[] content;
            try (InputStream input = openTemplate(loader, path)) {
                content = input.readAllBytes();
            }
            String format = sourceFormat(path);
            TemplateObject parsed = parseSingle(path, new ByteArrayInputStream(content), data);
            merged = mergeObjects("", merged, parsed);
            formatRoots.merge(format, parsed, (first, second) -> mergeObjects("", first, second));
            if ("ENV".equals(format)) {
                parseEnvironmentEntries(path, new ByteArrayInputStream(content)).forEach((name, value) ->
                        environmentVariables.put(name, toScalar(value, true)));
            } else {
                TemplateObject raw = parseRaw(path, new ByteArrayInputStream(content), data);
                rawFormatRoots.merge(format, raw, (first, second) -> mergeObjects("", first, second));
            }
            collectSourceFormats(parsed, "", format, sourceFormats);
            collectValueKeys(parsed, "", path, templatesByKey);
        }
        Map<String, List<String>> duplicateKeys = new LinkedHashMap<>();
        templatesByKey.forEach((key, templates) -> {
            if (templates.size() > 1) {
                duplicateKeys.put(key, templates);
            }
        });
        return new TemplateSchema(
                merged, sourceFormats, duplicateKeys, formatRoots, rawFormatRoots, environmentVariables);
    }

    private static void collectValueKeys(
            TemplateNode node, String path, String templatePath, Map<String, List<String>> templatesByKey) {
        if (node instanceof TemplateObject object) {
            object.fields().forEach((name, child) -> collectValueKeys(
                    child, path.isEmpty() ? name : path + "." + name, templatePath, templatesByKey));
            return;
        }
        List<String> templates = templatesByKey.computeIfAbsent(path, ignored -> new ArrayList<>());
        if (!templates.contains(templatePath)) {
            templates.add(templatePath);
        }
    }

    private static TemplateObject parseRaw(String path, InputStream input, Konfig.ValueObject<?> data)
            throws IOException {
        String fileName = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".yaml") || fileName.endsWith(".yml")) {
            return toObject(StructuredConfigurationLoader.loadYamlTree(input), UnaryOperator.identity(), false);
        }
        if (fileName.endsWith(".json")) {
            return toObject(StructuredConfigurationLoader.loadJsonTree(input), UnaryOperator.identity(), false);
        }
        if (fileName.endsWith(".toml")) {
            return toObject(StructuredConfigurationLoader.loadTomlTree(input), UnaryOperator.identity(), true);
        }
        if (fileName.endsWith(".xml")) {
            return toObject(StructuredConfigurationLoader.loadXmlTree(input, path), UnaryOperator.identity(), true);
        }
        if (fileName.endsWith(".properties")) {
            Properties loaded = new Properties();
            loaded.load(input);
            String delimiter = data.propertiesConfiguration().delimiter();
            Map<String, Object> root = new LinkedHashMap<>();
            for (String rawName : loaded.stringPropertyNames()) {
                String name = delimiter.isEmpty() || ".".equals(delimiter) ? rawName : rawName.replace(delimiter, ".");
                putTreeSegment(root, name.split("\\.", -1), 0, loaded.getProperty(rawName));
            }
            return toObject(root, UnaryOperator.identity(), true);
        }
        throw new IllegalArgumentException("Unsupported template format for " + path);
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
        String delimiter = data.systemEnvConfiguration().delimiter();
        for (Map.Entry<String, String> entry : parseEnvironmentEntries(path, input).entrySet()) {
            String propertyName = data.systemEnvConfiguration().toPropertyName(entry.getKey());
            if (!delimiter.isEmpty()) {
                propertyName = propertyName.replace(delimiter, ".");
            }
            if (propertyName.isBlank()) {
                throw new IOException("Invalid .env entry at " + path + ": environment variable name "
                        + entry.getKey() + " resolves to an empty path");
            }
            putTreeSegment(root, propertyName.split("\\.", -1), 0, entry.getValue());
        }
        return root;
    }

    private static Map<String, String> parseEnvironmentEntries(String path, InputStream input) throws IOException {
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
