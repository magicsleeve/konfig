package io.github.magicsleeve.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.magicsleeve.konfig.deserializer.JsonDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.JsonDeserializer;
import io.github.magicsleeve.konfig.deserializer.PropertiesDeserializer;
import io.github.magicsleeve.konfig.deserializer.SystemEnvDeserializer;
import io.github.magicsleeve.konfig.deserializer.TomlDeserializer;
import io.github.magicsleeve.konfig.deserializer.XmlDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.XmlDeserializer;
import io.github.magicsleeve.konfig.deserializer.YamlDeserializer;
import io.github.magicsleeve.konfig.locator.JsonLocator;
import io.github.magicsleeve.konfig.locator.NamingLocator;
import io.github.magicsleeve.konfig.locator.PropertiesLocator;
import io.github.magicsleeve.konfig.locator.TomlLocator;
import io.github.magicsleeve.konfig.locator.XmlLocator;
import io.github.magicsleeve.konfig.locator.YamlLocator;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.magicsleeve.konfig.schema.TemplateCollection;
import io.github.magicsleeve.konfig.schema.TemplateDocument;
import io.github.magicsleeve.konfig.schema.TemplateMap;
import io.github.magicsleeve.konfig.schema.TemplateNode;
import io.github.magicsleeve.konfig.schema.TemplateObject;
import io.github.magicsleeve.konfig.schema.TemplateScalar;
import io.github.magicsleeve.konfig.schema.TemplateSchema;
import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import javax.xml.parsers.DocumentBuilderFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.w3c.dom.Element;

final class KonfigEngine {

    static final String ENV = TemplateSchemaParser.ENV;
    static final List<String> STRUCTURED_FORMATS = List.of("YAML", "JSON", "TOML", "XML", "PROPERTIES");

    private final KonfigSettings settings;

    KonfigEngine(KonfigSettings settings) {
        this.settings = settings;
    }

    record Binding(
            List<Field> path,
            String propertyPath,
            FieldKey key,
            Map<String, String> keys,
            Map<String, Object> locators) {

        Field field() {
            return path.getLast();
        }

        boolean explicit() {
            return key != null;
        }

        boolean custom() {
            return key != null && key.customDeserializer();
        }

        String key(String format) {
            return keys.get(format);
        }

        Object locator(String format) {
            return locators.get(format);
        }

        String describeKey(String format) {
            String formatKey = keys.get(format);
            return formatKey == null ? propertyPath : formatKey;
        }

        boolean accepts(String format, TemplateSchema schema) {
            String formatKey = keys.get(format);
            if (formatKey == null) {
                return locators.containsKey(format) && schema.isEmpty();
            }
            return explicit() || schema.isEmpty() || declares(schema, format, formatKey);
        }
    }

    static boolean declares(TemplateSchema schema, String format, String key) {
        if (ENV.equals(format)) {
            return schema.environmentVariables().containsKey(key);
        }
        return TemplatePath.resolve(schema.formatRoots().get(format), key) != null;
    }

    List<Binding> bindings(Class<?> clazz, TemplateSchema schema) {
        List<Binding> bindings = new ArrayList<>();
        collectBindings(clazz, "", new ArrayList<>(), new HashSet<>(), schema, bindings);
        return bindings;
    }

    private void collectBindings(
            Class<?> type,
            String propertyPath,
            List<Field> path,
            Set<Class<?>> visiting,
            TemplateSchema schema,
            List<Binding> bindings) {
        if (!visiting.add(type)) {
            throw new IllegalArgumentException("Cyclic property type " + type.getName() + " at " + propertyPath);
        }
        for (Field field : propertiesOf(type)) {
            path.add(field);
            FieldKey key = FieldKey.of(field);
            String childPath = propertyPath.isEmpty() ? field.getName() : propertyPath + "." + field.getName();
            if (key != null && !key.customDeserializer() && !isLeaf(field.getType())) {
                throw new IllegalArgumentException(objectAnnotationMessage(field));
            }
            if (isLeaf(field.getType()) || (key != null && key.customDeserializer())) {
                Map<String, Object> locators = new LinkedHashMap<>();
                Map<String, String> keys = keysOf(key, field, propertyPath, schema, locators);
                bindings.add(new Binding(List.copyOf(path), childPath, key, keys, locators));
                if (!isLeaf(field.getType())) {
                    collectMixinBindings(field.getType(), childPath, path, visiting, schema, bindings);
                }
            } else if (key == null) {
                collectBindings(field.getType(), childPath, path, visiting, schema, bindings);
            }
            path.removeLast();
        }
        visiting.remove(type);
    }

    private void collectMixinBindings(
            Class<?> type,
            String propertyPath,
            List<Field> path,
            Set<Class<?>> visiting,
            TemplateSchema schema,
            List<Binding> bindings) {
        if (!visiting.add(type)) {
            throw new IllegalArgumentException("Cyclic property type " + type.getName() + " at " + propertyPath);
        }
        for (Field field : propertiesOf(type)) {
            FieldKey key = FieldKey.of(field);
            if (key == null && isLeaf(field.getType())) {
                continue;
            }
            path.add(field);
            String childPath = propertyPath + "." + field.getName();
            if (key == null) {
                collectMixinBindings(field.getType(), childPath, path, visiting, schema, bindings);
            } else {
                if (!key.customDeserializer() && !isLeaf(field.getType())) {
                    throw new IllegalArgumentException(objectAnnotationMessage(field));
                }
                Map<String, Object> locators = new LinkedHashMap<>();
                Map<String, String> keys = keysOf(key, field, propertyPath, schema, locators);
                bindings.add(new Binding(List.copyOf(path), childPath, key, keys, locators));
                if (!isLeaf(field.getType())) {
                    collectMixinBindings(field.getType(), childPath, path, visiting, schema, bindings);
                }
            }
            path.removeLast();
        }
        visiting.remove(type);
    }

    static String objectAnnotationMessage(Field field) {
        return "Key annotation on " + field.getDeclaringClass().getName() + "." + field.getName()
                + " must be placed on a value field, or declare a deserializer for the object";
    }

    private Map<String, String> keysOf(
            FieldKey key, Field field, String parentPath, TemplateSchema schema, Map<String, Object> locators) {
        String propertyPath = parentPath.isEmpty() ? field.getName() : parentPath + "." + field.getName();
        Map<String, String> keys = new LinkedHashMap<>();
        if (key == null) {
            for (String format : STRUCTURED_FORMATS) {
                Object locator = settings.locator(format);
                if (locator instanceof NamingLocator naming) {
                    keys.put(format, naming.key(propertyPath));
                } else {
                    locators.put(format, locator);
                    putIfPresent(keys, format, resolve(schema, format, propertyPath, locator));
                }
            }
            keys.put(ENV, environmentName("", propertyPath));
            return keys;
        }
        String format = key.format();
        if (key.environment()) {
            keys.put(ENV, key.namedExplicitly() ? key.name() : environmentName("", propertyPath));
            return keys;
        }
        Object locator = key.ownLocator() ? key.locatorInstance() : settings.locator(format);
        if (!key.namedExplicitly() && !(locator instanceof NamingLocator)) {
            locators.put(format, locator);
            putIfPresent(keys, format, resolve(schema, format, propertyPath, locator));
            return keys;
        }
        String ownKey = key.namedExplicitly() ? key.name() : ((NamingLocator) locator).name(field.getName());
        keys.put(format, !key.relative() || parentPath.isEmpty()
                ? ownKey
                : toTemplateKey(format, parentPath) + "." + ownKey);
        return keys;
    }

    private static void putIfPresent(Map<String, String> keys, String format, String key) {
        if (key != null) {
            keys.put(format, key);
        }
    }

    private static String resolve(TemplateSchema schema, String format, String propertyPath, Object locator) {
        for (TemplateDocument document : schema.documents(format)) {
            String key = switch (format) {
                case "XML" -> {
                    Element root = (Element) document.root();
                    yield NativeNodes.pathOf(root, ((XmlLocator) locator).locate(propertyPath, root));
                }
                case "PROPERTIES" -> {
                    @SuppressWarnings("unchecked")
                    Map<String, String> properties = (Map<String, String>) document.root();
                    yield ((PropertiesLocator) locator).locate(propertyPath, properties);
                }
                default -> {
                    JsonNode root = (JsonNode) document.root();
                    yield NativeNodes.pathOf(root, locateTree(format, locator, propertyPath, root));
                }
            };
            if (key != null && !key.isEmpty()) {
                return key;
            }
        }
        return null;
    }

    private static JsonNode locateTree(String format, Object locator, String propertyPath, JsonNode root) {
        return switch (format) {
            case "JSON" -> ((JsonLocator) locator).locate(propertyPath, root);
            case "YAML" -> ((YamlLocator) locator).locate(propertyPath, root);
            default -> ((TomlLocator) locator).locate(propertyPath, root);
        };
    }

    private static Object locateSource(String format, Object locator, String propertyPath, Object root) {
        if ("XML".equals(format)) {
            return ((XmlLocator) locator).locate(propertyPath, (Element) root);
        }
        return locateTree(format, locator, propertyPath, (JsonNode) root);
    }

    record Declaration(String format, String key, TemplateNode node) {
    }

    Declaration declaration(Binding binding, TemplateSchema schema) {
        String format;
        if (binding.explicit()) {
            format = binding.key().format();
            String key = binding.key(format);
            if (key == null || !declares(schema, format, key)) {
                return null;
            }
        } else {
            List<String> formats = new ArrayList<>();
            binding.keys().forEach((candidate, key) -> {
                if (declares(schema, candidate, key)) {
                    formats.add(candidate);
                }
            });
            if (formats.size() != 1) {
                return null;
            }
            format = formats.getFirst();
        }
        String key = binding.key(format);
        TemplateNode node = ENV.equals(format)
                ? schema.environmentVariables().get(key)
                : TemplatePath.resolve(schema.formatRoots().get(format), key).node();
        return new Declaration(format, key, node);
    }

    void applyTemplateDefaults(Class<?> clazz, TemplateSchema schema, Map<List<Field>, Object> values) {
        if (schema.isEmpty()) {
            return;
        }
        for (Binding binding : bindings(clazz, schema)) {
            Declaration declaration = declaration(binding, schema);
            if (declaration != null && declaration.node() instanceof TemplateScalar scalar
                    && scalar.defaultValue() != null) {
                put(values, binding, fieldValue(binding, declaration.format(), declaration.key(),
                        defaultNode(declaration.format(), scalar)));
            }
        }
    }

    private static Object defaultNode(String format, TemplateScalar scalar) {
        Object parsed = scalar.parsedDefault();
        return switch (format) {
            case "JSON", "YAML", "TOML" -> switch (parsed) {
                case Integer value -> JsonNodeFactory.instance.numberNode(value);
                case Long value -> JsonNodeFactory.instance.numberNode(value);
                case Double value -> JsonNodeFactory.instance.numberNode(value);
                case BigInteger value -> JsonNodeFactory.instance.numberNode(value);
                case BigDecimal value -> JsonNodeFactory.instance.numberNode(value);
                case Boolean value -> JsonNodeFactory.instance.booleanNode(value);
                default -> JsonNodeFactory.instance.textNode(scalar.defaultValue());
            };
            case "XML" -> xmlValue(scalar.defaultValue());
            default -> scalar.defaultValue();
        };
    }

    private static Element xmlValue(String text) {
        try {
            Element element = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
                    .createElement("value");
            element.setTextContent(text);
            return element;
        } catch (javax.xml.parsers.ParserConfigurationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    void checkRequired(Class<?> clazz, TemplateSchema schema, Map<List<Field>, Object> values)
            throws ReflectiveOperationException {
        if (schema.isEmpty()) {
            return;
        }
        List<String> missing = new ArrayList<>();
        for (Binding binding : bindings(clazz, schema)) {
            Declaration declaration = declaration(binding, schema);
            if (declaration == null) {
                continue;
            }
            Object value = values.get(binding.path());
            String location = declaration.format() + " '" + declaration.key() + "'";
            if (value == null) {
                if (required(declaration.node())) {
                    Field field = binding.field();
                    missing.add(location + " (" + field.getDeclaringClass().getName() + "." + field.getName() + ")");
                }
            } else if (!binding.custom()) {
                collectMissing(declaration.format(), declaration.node(), value, location, missing);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Required configuration values are missing: " + String.join(", ", missing));
        }
    }

    private static boolean required(TemplateNode node) {
        return switch (node) {
            case TemplateScalar scalar -> scalar.required();
            case TemplateMap map -> !map.nullable();
            default -> true;
        };
    }

    private void collectMissing(String format, TemplateNode node, Object value, String location, List<String> missing)
            throws ReflectiveOperationException {
        switch (node) {
            case TemplateCollection collection -> {
                List<?> items = value.getClass().isArray()
                        ? java.util.stream.IntStream.range(0, Array.getLength(value)).mapToObj(i -> Array.get(value, i))
                                .toList()
                        : (List<?>) value;
                for (int index = 0; index < items.size(); index++) {
                    collectMissingItem(format, collection.element(), items.get(index), location + "[" + index + "]",
                            missing);
                }
            }
            case TemplateMap map -> {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                    collectMissingItem(format, map.value(), entry.getValue(), location + "." + entry.getKey(), missing);
                }
            }
            case TemplateObject object -> {
                Map<String, Field> fields = new LinkedHashMap<>();
                for (Field field : propertiesOf(value.getClass())) {
                    FieldKey key = FieldKey.of(field);
                    fields.put(key != null && key.namedExplicitly() ? key.name() : toTemplateKey(format, field.getName()),
                            field);
                }
                for (Map.Entry<String, TemplateNode> entry : object.fields().entrySet()) {
                    Field field = fields.get(entry.getKey());
                    if (field == null) {
                        continue;
                    }
                    field.setAccessible(true);
                    collectMissingItem(format, entry.getValue(), field.get(value), location + "." + entry.getKey(),
                            missing);
                }
            }
            case TemplateScalar ignored -> {
            }
        }
    }

    private void collectMissingItem(
            String format, TemplateNode node, Object value, String location, List<String> missing)
            throws ReflectiveOperationException {
        if (value == null) {
            if (required(node)) {
                missing.add(location);
            }
            return;
        }
        collectMissing(format, node, value, location, missing);
    }

    String toTemplateKey(String format, String propertyName) {
        if (propertyName.isEmpty()) {
            return propertyName;
        }
        return settings.locator(format) instanceof NamingLocator naming ? naming.key(propertyName) : propertyName;
    }

    String environmentName(String prefix, String propertyPath) {
        String name = settings.toSystemEnvName(propertyPath);
        return prefix.isEmpty() ? name : prefix + settings.environmentDelimiter() + name;
    }

    ValueConverter valueConverter(String format) {
        if (ENV.equals(format)) {
            return new ValueConverter(UnaryOperator.identity());
        }
        return settings.locator(format) instanceof NamingLocator naming
                ? new ValueConverter(naming::name)
                : new ValueConverter(UnaryOperator.identity());
    }

    void applyStructured(
            Class<?> clazz,
            String format,
            StructuredConfigurationLoader.SourceDocument document,
            TemplateSchema schema,
            Map<List<Field>, Object> values) {
        List<Binding> bindings = bindings(clazz, schema);
        TemplateValueValidator.Exemptions exemptions = exemptions(bindings, format, schema);
        document.values().forEach((key, value) ->
                TemplateValueValidator.validate(schema, format, key, value, exemptions));
        for (Binding binding : bindings) {
            if (!binding.accepts(format, schema)) {
                continue;
            }
            String key = binding.key(format);
            if (key != null && !hasValueAt(document.values().keySet(), key)) {
                continue;
            }
            Object locator = binding.locator(format);
            Object node = locator == null
                    ? NativeNodes.find(document.root(), key)
                    : locateSource(format, locator, binding.propertyPath(), document.root());
            if (node != null && node != NativeNodes.MISSING) {
                put(values, binding, fieldValue(binding, format, binding.describeKey(format), node));
            }
        }
    }

    void applyProperties(
            Class<?> clazz, java.util.Properties loaded, TemplateSchema schema, Map<List<Field>, Object> values) {
        Map<String, String> source = new LinkedHashMap<>();
        loaded.stringPropertyNames().forEach(name -> source.put(
                TemplateSchemaParser.normalizePropertyName(name, settings.propertiesDelimiter()), loaded.getProperty(name)));
        applyProperties(clazz, source, schema, values);
    }

    private void applyProperties(
            Class<?> clazz, Map<String, String> source, TemplateSchema schema, Map<List<Field>, Object> values) {
        String format = "PROPERTIES";
        List<Binding> bindings = bindings(clazz, schema);
        TemplateValueValidator.Exemptions exemptions = exemptions(bindings, format, schema);
        source.forEach((key, value) -> TemplateValueValidator.validate(schema, format, key, value, exemptions));
        for (Binding binding : bindings) {
            if (!binding.accepts(format, schema)) {
                continue;
            }
            String key = binding.locator(format) instanceof PropertiesLocator locator
                    ? locator.locate(binding.propertyPath(), source)
                    : binding.key(format);
            if (key == null) {
                continue;
            }
            Object node = propertiesNode(source, key);
            if (node != null) {
                put(values, binding, fieldValue(binding, format, key, node));
            }
        }
    }

    void applyEnvironment(
            Class<?> clazz,
            Map<String, String> environment,
            String prefix,
            TemplateSchema schema,
            Map<List<Field>, Object> values) {
        for (Binding binding : bindings(clazz, schema)) {
            if (!binding.accepts(ENV, schema)) {
                continue;
            }
            String name = binding.explicit() ? binding.key(ENV) : environmentName(prefix, binding.propertyPath());
            Object node = environmentNode(environment, binding, name, prefix);
            if (node == null) {
                continue;
            }
            if (node instanceof String text) {
                TemplateValueValidator.validateEnvironment(schema, binding.key(ENV), text);
            }
            put(values, binding, fieldValue(binding, ENV, name, node));
        }
    }

    private TemplateValueValidator.Exemptions exemptions(
            List<Binding> bindings, String format, TemplateSchema schema) {
        Set<String> customKeys = new LinkedHashSet<>();
        for (Binding binding : bindings) {
            String key = binding.key(format);
            if (key != null && binding.custom() && binding.accepts(format, schema)) {
                customKeys.add(key);
            }
        }
        return new TemplateValueValidator.Exemptions(customKeys);
    }

    private static boolean hasValueAt(Set<String> keys, String key) {
        return keys.contains(key) || keys.stream().anyMatch(candidate -> candidate.startsWith(key + "."));
    }

    private static Object propertiesNode(Map<String, String> source, String key) {
        if (source.containsKey(key)) {
            return source.get(key);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        source.forEach((name, value) -> {
            if (name.startsWith(key + ".")) {
                String[] rest = name.substring(key.length() + 1).split("\\.", -1);
                String[] segments = new String[rest.length + 1];
                segments[0] = "value";
                System.arraycopy(rest, 0, segments, 1, rest.length);
                TemplateSchemaParser.putTreeSegment(root, segments, 0, value);
            }
        });
        return root.get("value");
    }

    private Object environmentNode(Map<String, String> environment, Binding binding, String name, String prefix) {
        if (environment.containsKey(name)) {
            return environment.get(name);
        }
        Field field = binding.field();
        String delimiter = settings.environmentDelimiter();
        if (isMapField(field)) {
            Map<String, Object> entries = new LinkedHashMap<>();
            String entryPrefix = name + delimiter;
            environment.forEach((candidate, value) -> {
                if (!delimiter.isEmpty() && candidate.startsWith(entryPrefix)) {
                    entries.put(candidate.substring(entryPrefix.length()), value);
                }
            });
            return entries.isEmpty() ? null : entries;
        }
        if (!isCollectionField(field)) {
            return null;
        }
        Class<?> elementType = collectionElementType(field);
        List<String> itemPaths = elementType == null || isLeaf(elementType) ? List.of() : itemPaths(elementType);
        List<Object> items = new ArrayList<>();
        for (int index = 0; ; index++) {
            if (itemPaths.isEmpty()) {
                String itemName = itemName(binding, name, prefix, index, null);
                if (!environment.containsKey(itemName)) {
                    break;
                }
                items.add(environment.get(itemName));
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            for (String itemPath : itemPaths) {
                String itemName = itemName(binding, name, prefix, index, itemPath);
                if (environment.containsKey(itemName)) {
                    TemplateSchemaParser.putTreeSegment(item, itemPath.split("\\.", -1), 0, environment.get(itemName));
                }
            }
            if (item.isEmpty()) {
                break;
            }
            items.add(item);
        }
        return items.isEmpty() ? null : items;
    }

    private String itemName(Binding binding, String name, String prefix, int index, String itemPath) {
        String suffix = itemPath == null ? String.valueOf(index) : index + "." + itemPath;
        if (!binding.explicit()) {
            return environmentName(prefix, binding.propertyPath() + "." + suffix);
        }
        String delimiter = settings.environmentDelimiter();
        return name + delimiter + settings.toSystemEnvName(suffix);
    }

    private static List<String> itemPaths(Class<?> type) {
        List<String> paths = new ArrayList<>();
        collectItemPaths(type, "", paths, new HashSet<>());
        return paths;
    }

    private static void collectItemPaths(Class<?> type, String prefix, List<String> paths, Set<Class<?>> visiting) {
        if (!visiting.add(type)) {
            return;
        }
        for (Field field : propertiesOf(type)) {
            String path = prefix.isEmpty() ? field.getName() : prefix + "." + field.getName();
            if (isLeaf(field.getType())) {
                paths.add(path);
            } else {
                collectItemPaths(field.getType(), path, paths, visiting);
            }
        }
        visiting.remove(type);
    }

    private void put(Map<List<Field>, Object> values, Binding binding, Object value) {
        values.put(binding.path(), value);
    }

    private Object fieldValue(Binding binding, String format, String key, Object node) {
        if (binding.custom()) {
            return checkedValue(binding, invoke(binding.key().deserializerInstance(), binding.key().format(), key, node));
        }
        Object deserializer = binding.key() != null && binding.key().defaultDeserializer()
                ? binding.key().deserializerInstance()
                : formatDeserializer(format);
        Object value = FieldKey.isDefaultDeserializer(deserializer.getClass())
                ? defaultValue(format, node)
                : invoke(deserializer, format, key, node);
        Field field = binding.field();
        if (value != null && boxed(field.getType()).isInstance(value) && !(value instanceof Map<?, ?>)
                && !(value instanceof List<?>)) {
            return value;
        }
        try {
            return valueConverter(format).convert(value, field);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Unable to convert " + format + " value at key '" + key + "' to "
                    + field.getType().getName() + ": " + exception.getMessage(), exception);
        }
    }

    private Object formatDeserializer(String format) {
        return settings.deserializer(format);
    }

    private static Object defaultValue(String format, Object node) {
        return switch (format) {
            case "JSON", "YAML", "TOML" -> JsonDefaultDeserializer.INSTANCE.deserialize((JsonNode) node);
            case "XML" -> node instanceof NativeNodes.RepeatedElements repeated
                    ? repeated.elements().stream().map(XmlDefaultDeserializer.INSTANCE::deserialize).toList()
                    : XmlDefaultDeserializer.INSTANCE.deserialize((Element) node);
            default -> node;
        };
    }

    private static Object invoke(Object deserializer, String format, String key, Object node) {
        try {
            return switch (deserializer) {
                case JsonDeserializer<?> jsonDeserializer -> jsonDeserializer.deserialize((JsonNode) node);
                case YamlDeserializer<?> yamlDeserializer -> yamlDeserializer.deserialize((JsonNode) node);
                case TomlDeserializer<?> tomlDeserializer -> tomlDeserializer.deserialize((JsonNode) node);
                case XmlDeserializer<?> xmlDeserializer -> xmlDeserializer.deserialize(
                        node instanceof NativeNodes.RepeatedElements repeated ? repeated.parent() : (Element) node);
                case PropertiesDeserializer<?> propertiesDeserializer -> propertiesDeserializer.deserialize(node);
                case SystemEnvDeserializer<?> environmentDeserializer ->
                        environmentDeserializer.deserialize((String) node);
                default -> throw new IllegalArgumentException(
                        deserializer.getClass().getName() + " is not a Konfig deserializer");
            };
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Unable to deserialize " + format + " value at key '" + key
                    + "' with " + deserializer.getClass().getName(), exception);
        }
    }

    private static Object checkedValue(Binding binding, Object value) {
        Field field = binding.field();
        String deserializer = binding.key().deserializer().getName();
        if (value != null && !boxed(field.getType()).isInstance(value)) {
            throw new IllegalArgumentException(deserializer + " returned " + value.getClass().getName() + " for "
                    + field.getDeclaringClass().getName() + "." + field.getName() + " of type "
                    + field.getType().getName());
        }
        if (value == null && field.getType().isPrimitive()) {
            throw new IllegalArgumentException(deserializer + " returned null for primitive "
                    + field.getDeclaringClass().getName() + "." + field.getName());
        }
        return value;
    }

    <T> T instantiate(Class<T> type, List<Field> path, Map<List<Field>, Object> values)
            throws ReflectiveOperationException {
        List<Field> fields = propertiesOf(type);
        Map<Field, Object> resolved = new LinkedHashMap<>();
        for (Field field : fields) {
            List<Field> childPath = new ArrayList<>(path);
            childPath.add(field);
            if (values.containsKey(childPath)) {
                Object value = values.get(childPath);
                resolved.put(field, value != null && !isLeaf(field.getType()) && hasValuesBelow(values, childPath)
                        ? overlay(value, field.getType(), childPath, values)
                        : value);
            } else if (!isValueField(field) || (!isLeaf(field.getType()) && hasValuesBelow(values, childPath))) {
                resolved.put(field, instantiate(field.getType(), childPath, values));
            }
        }
        return ValueConverter.createInstance(type, fields, resolved);
    }

    private Object overlay(Object base, Class<?> type, List<Field> path, Map<List<Field>, Object> values)
            throws ReflectiveOperationException {
        List<Field> fields = propertiesOf(type);
        Map<Field, Object> resolved = new LinkedHashMap<>();
        for (Field field : fields) {
            List<Field> childPath = new ArrayList<>(path);
            childPath.add(field);
            field.setAccessible(true);
            Object current = field.get(base);
            if (values.containsKey(childPath)) {
                Object value = values.get(childPath);
                resolved.put(field, value != null && !isLeaf(field.getType()) && hasValuesBelow(values, childPath)
                        ? overlay(value, field.getType(), childPath, values)
                        : value);
            } else if (current != null && !isLeaf(field.getType()) && hasValuesBelow(values, childPath)) {
                resolved.put(field, overlay(current, field.getType(), childPath, values));
            } else {
                resolved.put(field, current);
            }
        }
        return ValueConverter.createInstance(type, fields, resolved);
    }

    private static boolean hasValuesBelow(Map<List<Field>, Object> values, List<Field> path) {
        return values.keySet().stream().anyMatch(candidate ->
                candidate.size() > path.size() && candidate.subList(0, path.size()).equals(path));
    }

    static boolean isValueField(Field field) {
        return isLeaf(field.getType()) || FieldKey.hasCustomDeserializer(field);
    }

    static List<Field> propertiesOf(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        if (type.isRecord()) {
            for (RecordComponent component : type.getRecordComponents()) {
                try {
                    fields.add(type.getDeclaredField(component.getName()));
                } catch (NoSuchFieldException e) {
                    throw new IllegalStateException(e);
                }
            }
            return fields;
        }
        if (type.getSuperclass() != null && type.getSuperclass() != Object.class) {
            fields.addAll(propertiesOf(type.getSuperclass()));
        }
        for (Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && !Modifier.isTransient(field.getModifiers())
                    && !field.isSynthetic()) {
                fields.add(field);
            }
        }
        return fields;
    }

    static boolean isLeaf(Class<?> type) {
        return type.isPrimitive()
                || type.isEnum()
                || type.isArray()
                || List.class.isAssignableFrom(type)
                || type.getPackageName().startsWith("java.");
    }

    static boolean isMapField(Field field) {
        return Map.class.isAssignableFrom(field.getType());
    }

    static boolean isCollectionField(Field field) {
        return field.getType().isArray() || List.class.isAssignableFrom(field.getType());
    }

    static Class<?> collectionElementType(Field field) {
        if (field.getType().isArray()) {
            return field.getType().getComponentType();
        }
        if (field.getGenericType() instanceof ParameterizedType parameterizedType
                && parameterizedType.getActualTypeArguments()[0] instanceof Class<?> elementType) {
            return elementType;
        }
        return null;
    }

    static Type mapValueType(Type genericType) {
        if (!(genericType instanceof ParameterizedType parameterizedType)
                || parameterizedType.getActualTypeArguments().length != 2
                || parameterizedType.getActualTypeArguments()[0] != String.class) {
            return null;
        }
        Type valueType = parameterizedType.getActualTypeArguments()[1];
        return rawType(valueType) == null ? null : valueType;
    }

    static Class<?> rawType(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterizedType && parameterizedType.getRawType() instanceof Class<?> clazz) {
            return clazz;
        }
        return null;
    }

    static Class<?> boxed(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        return Array.get(Array.newInstance(type, 1), 0).getClass();
    }
}
