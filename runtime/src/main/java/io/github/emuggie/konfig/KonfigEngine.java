package io.github.emuggie.konfig;

import io.github.emuggie.konfig.configuration.JsonConfiguration;
import io.github.emuggie.konfig.configuration.PropertiesConfiguration;
import io.github.emuggie.konfig.configuration.SystemEnvConfiguration;
import io.github.emuggie.konfig.configuration.XmlConfiguration;
import io.github.emuggie.konfig.configuration.YamlConfiguration;
import io.github.emuggie.konfig.configuration.TomlConfiguration;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class KonfigEngine {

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
            JsonConfiguration json) {
        this(systemEnv, properties, yaml, xml, json, TomlConfiguration.DEFAULT);
    }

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

    Map<String, List<Field>> getSystemEnvNames(Class<?> clazz, String prefix) {
        Map<String, List<Field>> names = new LinkedHashMap<>();
        collectSystemEnvNames(clazz, prefix, new ArrayList<>(), new HashSet<>(), names);
        return names;
    }

    Map<String, List<Field>> getPropertyPaths(Class<?> clazz) {
        Map<String, List<Field>> paths = new LinkedHashMap<>();
        collectPropertyPaths(clazz, "", new ArrayList<>(), new HashSet<>(), paths);
        return paths;
    }

    Map<String, Map<String, List<List<Field>>>> getAnnotatedPaths(Class<?> clazz) {
        Map<String, Map<String, List<List<Field>>>> paths = new LinkedHashMap<>();
        collectAnnotatedPaths(clazz, "", new ArrayList<>(), new HashSet<>(), paths);
        return paths;
    }

    String toTemplateKey(String format, String propertyName) {
        if (propertyName.isEmpty()) {
            return propertyName;
        }
        PropertyNameConverter converter = converterOf(format);
        return converter == null ? propertyName : converter.toPropertyKey(propertyName, ".");
    }

    String fromTemplateKey(String format, String templateKey) {
        PropertyNameConverter converter = converterOf(format);
        return converter == null ? templateKey : converter.toPropertyName(templateKey, ".");
    }

    String toEnvironmentPropertyName(String name) {
        String propertyName = systemEnv.toPropertyName(name);
        String delimiter = systemEnv.delimiter();
        return delimiter.isEmpty() ? propertyName : propertyName.replace(delimiter, ".");
    }

    String toRawPropertiesKey(String key) {
        String delimiter = properties.delimiter();
        return delimiter.isEmpty() || ".".equals(delimiter) ? key : key.replace(delimiter, ".");
    }

    private PropertyNameConverter converterOf(String format) {
        return switch (format) {
            case "YAML" -> yaml.converter();
            case "JSON" -> json.converter();
            case "TOML" -> toml.converter();
            case "XML" -> xml.converter();
            case "PROPERTIES" -> properties.converter();
            default -> null;
        };
    }

    String toPropertyName(String key) {
        return properties.toPropertyName(key);
    }

    String toXmlPropertyName(String key) {
        return xml.toPropertyName(key);
    }

    String toYamlPropertyName(String key) {
        return yaml.toPropertyName(key);
    }

    String toJsonPropertyName(String key) {
        return json.toPropertyName(key);
    }

    String toTomlPropertyName(String key) {
        return toml.toPropertyName(key);
    }

    String toIndexedSystemEnvPropertyName(String key, String prefix) {
        String delimiter = systemEnv.delimiter();
        String propertyKey = systemEnv.toPropertyName(key);
        String prefixKey = systemEnv.toPropertyName(systemEnv.toSystemEnvName(prefix));
        if (!prefixKey.isEmpty()) {
            String prefixWithDelimiter = prefixKey + delimiter;
            if (!propertyKey.startsWith(prefixWithDelimiter)) {
                return null;
            }
            propertyKey = propertyKey.substring(prefixWithDelimiter.length());
        }
        return delimiter.isEmpty() ? propertyKey : propertyKey.replace(delimiter, ".");
    }

    Map<String, String> getIndexedSystemEnvPropertyNames(
            Class<?> clazz, String prefix, Set<String> environmentNames) {
        Map<String, String> names = new LinkedHashMap<>();
        String delimiter = systemEnv.delimiter();
        if (delimiter.isEmpty()) {
            return names;
        }
        for (Map.Entry<String, List<Field>> entry : getPropertyPaths(clazz).entrySet()) {
            Field collectionField = entry.getValue().getLast();
            Class<?> elementType = collectionElementType(collectionField);
            if (elementType == null || elementType.getPackageName().startsWith("java.")) {
                continue;
            }

            String collectionPropertyName = entry.getKey().replace(".", delimiter);
            String environmentPrefix = prefix.isEmpty()
                    ? collectionPropertyName
                    : prefix + delimiter + collectionPropertyName;
            String encodedPrefix = systemEnv.toSystemEnvName(environmentPrefix) + delimiter;
            for (String environmentName : environmentNames) {
                if (!environmentName.startsWith(encodedPrefix)) {
                    continue;
                }
                String suffix = environmentName.substring(encodedPrefix.length());
                int delimiterIndex = suffix.indexOf(delimiter);
                if (delimiterIndex < 1) {
                    continue;
                }
                String indexText = suffix.substring(0, delimiterIndex);
                if (!indexText.chars().allMatch(Character::isDigit)) {
                    continue;
                }
                String itemPropertyName = suffix.substring(delimiterIndex + delimiter.length());
                for (String itemPath : getPropertyPaths(elementType).keySet()) {
                    String encodedItemPath = systemEnv.toSystemEnvName(itemPath.replace(".", delimiter));
                    if (itemPropertyName.equals(encodedItemPath)) {
                        names.put(environmentName, entry.getKey() + "." + indexText + "." + itemPath);
                        break;
                    }
                }
            }
        }
        return names;
    }

    void putPropertyValue(
            Map<String, List<Field>> propertyPaths,
            Map<List<Field>, Object> values,
            String propertyName,
            Object value) {
        List<Field> directPath = propertyPaths.get(propertyName);
        if (directPath != null) {
            values.put(directPath, value);
            return;
        }

        for (Map.Entry<String, List<Field>> entry : propertyPaths.entrySet()) {
            Field field = entry.getValue().getLast();
            if (!isCollectionField(field)) {
                continue;
            }
            String prefix = entry.getKey() + ".";
            if (!propertyName.startsWith(prefix)) {
                continue;
            }
            String[] segments = propertyName.substring(prefix.length()).split("\\.", -1);
            int index;
            try {
                index = Integer.parseInt(segments[0]);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Expected a numeric index in property " + propertyName, exception);
            }
            if (index < 0 || index > 10000) {
                throw new IllegalArgumentException("Collection index is out of range in property " + propertyName);
            }

            List<Object> items = new ArrayList<>();
            Object existing = values.get(entry.getValue());
            if (existing instanceof List<?> existingItems) {
                items.addAll(existingItems);
            } else if (existing != null) {
                throw new IllegalArgumentException("Cannot mix indexed and scalar values for " + entry.getKey());
            }
            while (items.size() <= index) {
                items.add(null);
            }
            if (segments.length == 1) {
                items.set(index, value);
            } else {
                Object item = items.get(index);
                Map<String, Object> itemProperties;
                if (item == null) {
                    itemProperties = new LinkedHashMap<>();
                } else if (item instanceof Map<?, ?> existingProperties) {
                    itemProperties = new LinkedHashMap<>();
                    existingProperties.forEach((key, nestedValue) ->
                            itemProperties.put((String) key, nestedValue));
                } else {
                    throw new IllegalArgumentException("Cannot mix indexed and scalar values for " + propertyName);
                }
                putNestedProperty(itemProperties, segments, 1, value);
                items.set(index, itemProperties);
            }
            values.put(entry.getValue(), items);
            return;
        }
    }

    private void collectPropertyPaths(
            Class<?> type, String propertyName, List<Field> path, Set<Class<?>> visiting, Map<String, List<Field>> names) {
        if (!visiting.add(type)) {
            throw new IllegalArgumentException("Cyclic property type " + type.getName() + " at " + propertyName);
        }
        for (Field field : propertiesOf(type)) {
            if (FieldKey.isAnnotated(field)) {
                continue;
            }
            String childName = propertyName.isEmpty() ? field.getName() : propertyName + "." + field.getName();
            path.add(field);
            if (isLeaf(field.getType())) {
                names.put(childName, List.copyOf(path));
            } else {
                collectPropertyPaths(field.getType(), childName, path, visiting, names);
            }
            path.removeLast();
        }
        visiting.remove(type);
    }

    private void collectSystemEnvNames(
            Class<?> type, String propertyName, List<Field> path, Set<Class<?>> visiting, Map<String, List<Field>> names) {
        if (!visiting.add(type)) {
            throw new IllegalArgumentException("Cyclic property type " + type.getName() + " at " + propertyName);
        }
        for (Field field : propertiesOf(type)) {
            if (FieldKey.isAnnotated(field)) {
                continue;
            }
            String childName = propertyName.isEmpty()
                    ? field.getName()
                    : propertyName + systemEnv.delimiter() + field.getName();
            path.add(field);
            if (isLeaf(field.getType())) {
                names.put(systemEnv.toSystemEnvName(childName), List.copyOf(path));
            } else {
                collectSystemEnvNames(field.getType(), childName, path, visiting, names);
            }
            path.removeLast();
        }
        visiting.remove(type);
    }

    private void collectAnnotatedPaths(
            Class<?> type,
            String propertyName,
            List<Field> path,
            Set<Class<?>> visiting,
            Map<String, Map<String, List<List<Field>>>> paths) {
        if (!visiting.add(type)) {
            throw new IllegalArgumentException("Cyclic property type " + type.getName() + " at " + propertyName);
        }
        for (Field field : propertiesOf(type)) {
            path.add(field);
            FieldKey key = FieldKey.of(field);
            if (key != null) {
                if (isLeaf(field.getType())) {
                    String templateKey = key.environment()
                            ? key.name()
                            : key.templateKey(toTemplateKey(key.format(), propertyName));
                    paths.computeIfAbsent(key.format(), ignored -> new LinkedHashMap<>())
                            .computeIfAbsent(templateKey, ignored -> new ArrayList<>())
                            .add(List.copyOf(path));
                }
            } else if (!isLeaf(field.getType())) {
                String childName = propertyName.isEmpty() ? field.getName() : propertyName + "." + field.getName();
                collectAnnotatedPaths(field.getType(), childName, path, visiting, paths);
            }
            path.removeLast();
        }
        visiting.remove(type);
    }

    <T> T instantiate(Class<T> type, List<Field> path, Map<List<Field>, Object> values)
            throws ReflectiveOperationException {
        List<Field> fields = propertiesOf(type);
        Map<Field, Object> resolved = new LinkedHashMap<>();
        for (Field field : fields) {
            List<Field> childPath = new ArrayList<>(path);
            childPath.add(field);
            if (!isLeaf(field.getType())) {
                resolved.put(field, instantiate(field.getType(), childPath, values));
            } else if (values.containsKey(childPath)) {
                resolved.put(field, convert(values.get(childPath), field));
            }
        }
        return createInstance(type, fields, resolved);
    }

    private Object instantiateFromMap(Class<?> type, Map<?, ?> source) throws ReflectiveOperationException {
        List<Field> fields = propertiesOf(type);
        Map<Field, Object> resolved = new LinkedHashMap<>();
        for (Field field : fields) {
            if (!source.containsKey(field.getName())) {
                continue;
            }
            Object value = source.get(field.getName());
            if (isLeaf(field.getType())) {
                resolved.put(field, convert(value, field));
            } else if (value instanceof Map<?, ?> nested) {
                resolved.put(field, instantiateFromMap(field.getType(), nested));
            } else {
                throw new IllegalArgumentException("Expected a mapping for property " + field.getName());
            }
        }
        return createInstance(type, fields, resolved);
    }

    private <T> T createInstance(Class<T> type, List<Field> fields, Map<Field, Object> resolved)
            throws ReflectiveOperationException {
        if (type.isRecord()) {
            Class<?>[] parameterTypes = new Class<?>[fields.size()];
            Object[] arguments = new Object[fields.size()];
            for (int i = 0; i < fields.size(); i++) {
                Field field = fields.get(i);
                parameterTypes[i] = field.getType();
                arguments[i] = resolved.containsKey(field) ? resolved.get(field) : defaultValue(field.getType());
            }
            Constructor<T> constructor = type.getDeclaredConstructor(parameterTypes);
            constructor.setAccessible(true);
            return constructor.newInstance(arguments);
        }
        Constructor<T> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        T instance = constructor.newInstance();
        for (Map.Entry<Field, Object> entry : resolved.entrySet()) {
            entry.getKey().setAccessible(true);
            entry.getKey().set(instance, entry.getValue());
        }
        return instance;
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

    private void putNestedProperty(Map<String, Object> target, String[] path, int offset, Object value) {
        Map<String, Object> current = target;
        for (int i = offset; i < path.length - 1; i++) {
            Object child = current.get(path[i]);
            if (child instanceof Map<?, ?> nested) {
                @SuppressWarnings("unchecked")
                Map<String, Object> nestedProperties = (Map<String, Object>) nested;
                current = nestedProperties;
            } else {
                Map<String, Object> nestedProperties = new LinkedHashMap<>();
                current.put(path[i], nestedProperties);
                current = nestedProperties;
            }
        }
        current.put(path[path.length - 1], value);
    }

    private Object defaultValue(Class<?> type) {
        return type.isPrimitive() ? Array.get(Array.newInstance(type, 1), 0) : null;
    }

    private Object convert(Object value, Field field) {
        return convert(value, field.getType(), field.getGenericType());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object convert(Object value, Class<?> type, Type genericType) {
        if (value == null) {
            if (type.isPrimitive()) {
                throw new IllegalArgumentException("Cannot assign null to " + type.getName());
            }
            return null;
        }
        if (type.isArray()) {
            List<?> items = collectionValues(value);
            Class<?> componentType = type.getComponentType();
            Object array = Array.newInstance(componentType, items.size());
            for (int i = 0; i < items.size(); i++) {
                Array.set(array, i, convert(items.get(i), componentType, componentType));
            }
            return array;
        }
        if (List.class.isAssignableFrom(type)) {
            if (!type.isAssignableFrom(ArrayList.class)) {
                throw new IllegalArgumentException("Unsupported list type " + type.getName());
            }
            if (!(genericType instanceof ParameterizedType parameterizedType)
                    || !(parameterizedType.getActualTypeArguments()[0] instanceof Class<?> elementType)) {
                throw new IllegalArgumentException("List properties must declare a concrete element type");
            }
            List<Object> result = new ArrayList<>();
            for (Object item : collectionValues(value)) {
                result.add(convert(item, elementType, elementType));
            }
            return result;
        }
        if (value instanceof Map<?, ?> mapping) {
            if (Map.class.isAssignableFrom(type)) {
                throw new IllegalArgumentException("Map properties are not supported");
            }
            try {
                return instantiateFromMap(type, mapping);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalArgumentException("Unable to create property type " + type.getName(), exception);
            }
        }
        if (value instanceof List<?>) {
            throw new IllegalArgumentException("Cannot convert a collection to " + type.getName());
        }
        if (value instanceof Date date) {
            if (type == Instant.class) {
                return date.toInstant();
            }
            if (type == LocalDateTime.class) {
                return LocalDateTime.ofInstant(date.toInstant(), ZoneOffset.UTC);
            }
            if (type == LocalDate.class) {
                return date.toInstant().atOffset(ZoneOffset.UTC).toLocalDate();
            }
            if (type == LocalTime.class) {
                return date.toInstant().atOffset(ZoneOffset.UTC).toLocalTime();
            }
        }
        String text = value instanceof String string ? string : String.valueOf(value);
        if (type == String.class || type == CharSequence.class || type == Object.class) {
            return text;
        }
        if (type == boolean.class || type == Boolean.class) {
            return Boolean.parseBoolean(text);
        }
        if (type == char.class || type == Character.class) {
            if (text.length() != 1) {
                throw new IllegalArgumentException("Cannot convert '" + text + "' to " + type.getName());
            }
            return text.charAt(0);
        }
        if (type == byte.class || type == Byte.class) {
            return Byte.parseByte(text);
        }
        if (type == short.class || type == Short.class) {
            return Short.parseShort(text);
        }
        if (type == int.class || type == Integer.class) {
            return Integer.parseInt(text);
        }
        if (type == long.class || type == Long.class) {
            return Long.parseLong(text);
        }
        if (type == float.class || type == Float.class) {
            return Float.parseFloat(text);
        }
        if (type == double.class || type == Double.class) {
            return Double.parseDouble(text);
        }
        if (type == BigDecimal.class) {
            return new BigDecimal(text);
        }
        if (type == BigInteger.class) {
            return new BigInteger(text);
        }
        if (type == LocalDateTime.class) {
            return LocalDateTime.parse(text);
        }
        if (type == LocalDate.class) {
            return LocalDate.parse(text);
        }
        if (type == LocalTime.class) {
            return LocalTime.parse(text);
        }
        if (type == Instant.class) {
            return Instant.parse(text);
        }
        if (type.isEnum()) {
            return Enum.valueOf((Class<? extends Enum>) type, text);
        }
        throw new IllegalArgumentException("Unsupported property type " + type.getName());
    }

    private List<?> collectionValues(Object value) {
        if (value instanceof List<?> items) {
            return items;
        }
        if (value instanceof String string) {
            if (string.isEmpty()) {
                return List.of();
            }
            return Arrays.stream(string.split(",", -1)).map(String::trim).toList();
        }
        throw new IllegalArgumentException("Expected a sequence or comma-separated value");
    }
}
