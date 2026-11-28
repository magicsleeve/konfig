package io.github.emuggie.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.emuggie.konfig.configuration.JsonConfiguration;
import io.github.emuggie.konfig.configuration.PropertiesConfiguration;
import io.github.emuggie.konfig.configuration.SystemEnvConfiguration;
import io.github.emuggie.konfig.configuration.TomlConfiguration;
import io.github.emuggie.konfig.configuration.XmlConfiguration;
import io.github.emuggie.konfig.configuration.YamlConfiguration;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import io.github.emuggie.konfig.converter.SystemEnvNameConverter;
import io.github.emuggie.konfig.deserializer.JsonDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.JsonDeserializer;
import io.github.emuggie.konfig.deserializer.PropertiesDeserializer;
import io.github.emuggie.konfig.deserializer.SystemEnvDeserializer;
import io.github.emuggie.konfig.deserializer.TomlDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.TomlDeserializer;
import io.github.emuggie.konfig.deserializer.XmlDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.XmlDeserializer;
import io.github.emuggie.konfig.deserializer.YamlDeserializer;
import io.github.emuggie.konfig.schema.TemplateSchema;
import java.lang.reflect.Array;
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

    private final SystemEnvConfiguration systemEnv;
    private final PropertiesConfiguration properties;
    private final YamlConfiguration yaml;
    private final XmlConfiguration xml;
    private final JsonConfiguration json;
    private final TomlConfiguration toml;

    KonfigEngine(
            SystemEnvConfiguration systemEnv,
            PropertiesConfiguration properties,
            YamlConfiguration yaml,
            XmlConfiguration xml,
            JsonConfiguration json,
            TomlConfiguration toml) {
        this.systemEnv = systemEnv;
        this.properties = properties;
        this.yaml = yaml;
        this.xml = xml;
        this.json = json;
        this.toml = toml;
    }

    record Binding(List<Field> path, String propertyPath, FieldKey key, Map<String, String> keys) {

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

        boolean accepts(String format, TemplateSchema schema) {
            String formatKey = keys.get(format);
            if (formatKey == null) {
                return false;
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

    List<Binding> bindings(Class<?> clazz) {
        List<Binding> bindings = new ArrayList<>();
        collectBindings(clazz, "", new ArrayList<>(), new HashSet<>(), bindings);
        return bindings;
    }

    private void collectBindings(
            Class<?> type, String propertyPath, List<Field> path, Set<Class<?>> visiting, List<Binding> bindings) {
        if (!visiting.add(type)) {
            throw new IllegalArgumentException("Cyclic property type " + type.getName() + " at " + propertyPath);
        }
        for (Field field : propertiesOf(type)) {
            path.add(field);
            FieldKey key = FieldKey.of(field);
            String childPath = propertyPath.isEmpty() ? field.getName() : propertyPath + "." + field.getName();
            if (isLeaf(field.getType()) || (key != null && key.customDeserializer())) {
                bindings.add(new Binding(List.copyOf(path), childPath, key, keysOf(key, field, propertyPath)));
            } else if (key == null) {
                collectBindings(field.getType(), childPath, path, visiting, bindings);
            }
            path.removeLast();
        }
        visiting.remove(type);
    }

    private Map<String, String> keysOf(FieldKey key, Field field, String parentPath) {
        if (key != null) {
            return Map.of(key.format(), annotatedKey(key, field, parentPath));
        }
        String propertyPath = parentPath.isEmpty() ? field.getName() : parentPath + "." + field.getName();
        Map<String, String> keys = new LinkedHashMap<>();
        for (String format : STRUCTURED_FORMATS) {
            keys.put(format, toTemplateKey(format, propertyPath));
        }
        keys.put(ENV, environmentName("", propertyPath));
        return keys;
    }

    String annotatedKey(FieldKey key, Field field, String parentPropertyName) {
        if (key.environment()) {
            if (key.namedExplicitly()) {
                return key.name();
            }
            String delimiter = systemEnv.delimiter();
            String path = parentPropertyName.isEmpty()
                    ? field.getName()
                    : parentPropertyName.replace(".", delimiter) + delimiter + field.getName();
            SystemEnvNameConverter converter = key.customConverter()
                    ? key.systemEnvNameConverter()
                    : systemEnv.converter();
            return converter.toSystemEnvName(path, delimiter);
        }
        String ownKey;
        if (key.namedExplicitly()) {
            ownKey = key.name();
        } else if (key.customConverter()) {
            ownKey = key.propertyNameConverter().toPropertyKey(field.getName(), ".");
        } else {
            ownKey = toTemplateKey(key.format(), field.getName());
        }
        if (!key.relative() || parentPropertyName.isEmpty()) {
            return ownKey;
        }
        return toTemplateKey(key.format(), parentPropertyName) + "." + ownKey;
    }

    String toTemplateKey(String format, String propertyName) {
        return propertyName.isEmpty() ? propertyName : converterOf(format).toPropertyKey(propertyName, ".");
    }

    String environmentName(String prefix, String propertyPath) {
        String delimiter = systemEnv.delimiter();
        String path = delimiter.isEmpty() ? propertyPath : propertyPath.replace(".", delimiter);
        return systemEnv.toSystemEnvName(prefix.isEmpty() ? path : prefix + delimiter + path);
    }

    private PropertyNameConverter converterOf(String format) {
        return switch (format) {
            case "YAML" -> yaml.converter();
            case "JSON" -> json.converter();
            case "TOML" -> toml.converter();
            case "XML" -> xml.converter();
            case "PROPERTIES" -> properties.converter();
            default -> throw new IllegalArgumentException("Unsupported format " + format);
        };
    }

    ValueConverter valueConverter(String format) {
        if (ENV.equals(format)) {
            return new ValueConverter(UnaryOperator.identity());
        }
        PropertyNameConverter converter = converterOf(format);
        return new ValueConverter(name -> converter.toPropertyKey(name, "."));
    }

    void applyStructured(
            Class<?> clazz,
            String format,
            StructuredConfigurationLoader.SourceDocument document,
            TemplateSchema schema,
            Map<List<Field>, Object> values) {
        List<Binding> bindings = bindings(clazz);
        TemplateValueValidator.Exemptions exemptions = exemptions(bindings, format, schema);
        document.values().forEach((key, value) ->
                TemplateValueValidator.validate(schema, format, key, value, exemptions));
        for (Binding binding : bindings) {
            if (!binding.accepts(format, schema)) {
                continue;
            }
            String key = binding.key(format);
            if (!hasValueAt(document.values().keySet(), key)) {
                continue;
            }
            Object node = NativeNodes.find(document.root(), key);
            if (node != NativeNodes.MISSING) {
                put(values, binding, fieldValue(binding, format, key, node));
            }
        }
    }

    void applyProperties(
            Class<?> clazz, java.util.Properties loaded, TemplateSchema schema, Map<List<Field>, Object> values) {
        Map<String, String> source = new LinkedHashMap<>();
        loaded.stringPropertyNames().forEach(name -> source.put(
                TemplateSchemaParser.normalizePropertyName(name, properties.delimiter()), loaded.getProperty(name)));
        applyProperties(clazz, source, schema, values);
    }

    private void applyProperties(
            Class<?> clazz, Map<String, String> source, TemplateSchema schema, Map<List<Field>, Object> values) {
        String format = "PROPERTIES";
        List<Binding> bindings = bindings(clazz);
        TemplateValueValidator.Exemptions exemptions = exemptions(bindings, format, schema);
        source.forEach((key, value) -> TemplateValueValidator.validate(schema, format, key, value, exemptions));
        for (Binding binding : bindings) {
            if (!binding.accepts(format, schema)) {
                continue;
            }
            String key = binding.key(format);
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
        for (Binding binding : bindings(clazz)) {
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
        Set<String> mapKeys = new LinkedHashSet<>();
        Set<String> customKeys = new LinkedHashSet<>();
        for (Binding binding : bindings) {
            if (!binding.accepts(format, schema)) {
                continue;
            }
            if (binding.custom()) {
                customKeys.add(binding.key(format));
            } else if (isMapField(binding.field())) {
                mapKeys.add(binding.key(format));
            }
        }
        return new TemplateValueValidator.Exemptions(mapKeys, customKeys);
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
        String delimiter = systemEnv.delimiter();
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
        String delimiter = systemEnv.delimiter();
        return name + delimiter + systemEnv.toSystemEnvName(suffix.replace(".", delimiter));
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
        Object existing = values.get(binding.path());
        if (!binding.custom() && isMapField(binding.field())
                && existing instanceof Map<?, ?> existingEntries && value instanceof Map<?, ?> entries) {
            Map<Object, Object> merged = new LinkedHashMap<>(existingEntries);
            merged.putAll(entries);
            values.put(binding.path(), merged);
            return;
        }
        values.put(binding.path(), value);
    }

    private Object fieldValue(Binding binding, String format, String key, Object node) {
        if (binding.custom()) {
            return deserialize(binding, key, node);
        }
        Object value = switch (format) {
            case "JSON" -> JsonDefaultDeserializer.INSTANCE.deserialize((JsonNode) node);
            case "TOML" -> TomlDefaultDeserializer.INSTANCE.deserialize(node);
            case "XML" -> node instanceof NativeNodes.RepeatedElements repeated
                    ? repeated.elements().stream().map(XmlDefaultDeserializer.INSTANCE::deserialize).toList()
                    : XmlDefaultDeserializer.INSTANCE.deserialize((Element) node);
            default -> node;
        };
        try {
            return valueConverter(format).convert(value, binding.field());
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Unable to convert " + format + " value at key '" + key + "' to "
                    + binding.field().getType().getName() + ": " + exception.getMessage(), exception);
        }
    }

    private Object deserialize(Binding binding, String key, Object node) {
        Object deserializer = binding.key().deserializerInstance();
        Object value;
        try {
            value = switch (deserializer) {
                case JsonDeserializer<?> jsonDeserializer -> jsonDeserializer.deserialize((JsonNode) node);
                case YamlDeserializer<?> yamlDeserializer -> yamlDeserializer.deserialize(node);
                case TomlDeserializer<?> tomlDeserializer -> tomlDeserializer.deserialize(node);
                case XmlDeserializer<?> xmlDeserializer -> xmlDeserializer.deserialize(
                        node instanceof NativeNodes.RepeatedElements repeated ? repeated.parent() : (Element) node);
                case PropertiesDeserializer<?> propertiesDeserializer -> propertiesDeserializer.deserialize(node);
                case SystemEnvDeserializer<?> environmentDeserializer ->
                        environmentDeserializer.deserialize((String) node);
                default -> throw new IllegalArgumentException(
                        deserializer.getClass().getName() + " is not a Konfig deserializer");
            };
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Unable to deserialize " + binding.key().format() + " value at key '"
                    + key + "' with " + deserializer.getClass().getName(), exception);
        }
        Field field = binding.field();
        if (value != null && !boxed(field.getType()).isInstance(value)) {
            throw new IllegalArgumentException(deserializer.getClass().getName() + " returned "
                    + value.getClass().getName() + " for " + field.getDeclaringClass().getName() + "."
                    + field.getName() + " of type " + field.getType().getName());
        }
        if (value == null && field.getType().isPrimitive()) {
            throw new IllegalArgumentException(deserializer.getClass().getName() + " returned null for primitive "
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
                resolved.put(field, values.get(childPath));
            } else if (!isValueField(field)) {
                resolved.put(field, instantiate(field.getType(), childPath, values));
            }
        }
        return ValueConverter.createInstance(type, fields, resolved);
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
            if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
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
