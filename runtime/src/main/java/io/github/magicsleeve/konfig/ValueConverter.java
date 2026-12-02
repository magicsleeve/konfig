package io.github.magicsleeve.konfig;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

final class ValueConverter {

    private final UnaryOperator<String> keyNamer;

    ValueConverter(UnaryOperator<String> keyNamer) {
        this.keyNamer = keyNamer;
    }

    Object convert(Object value, Field field) {
        return convert(value, field.getType(), field.getGenericType());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    Object convert(Object value, Class<?> type, Type genericType) {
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
        if (Map.class.isAssignableFrom(type)) {
            return convertMap(value, type, genericType);
        }
        if (value instanceof Map<?, ?> mapping) {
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

    private Object instantiateFromMap(Class<?> type, Map<?, ?> source) throws ReflectiveOperationException {
        List<Field> fields = KonfigEngine.propertiesOf(type);
        Map<Field, Object> resolved = new LinkedHashMap<>();
        for (Field field : fields) {
            String key = keyOf(field);
            if (source.containsKey(key)) {
                resolved.put(field, convert(source.get(key), field));
            }
        }
        return createInstance(type, fields, resolved);
    }

    private String keyOf(Field field) {
        FieldKey key = FieldKey.of(field);
        return key != null && key.namedExplicitly() ? key.name() : keyNamer.apply(field.getName());
    }

    private Map<String, Object> convertMap(Object value, Class<?> type, Type genericType) {
        if (!(value instanceof Map<?, ?> mapping)) {
            throw new IllegalArgumentException("Expected a mapping for " + type.getName());
        }
        if (!type.isAssignableFrom(LinkedHashMap.class)) {
            throw new IllegalArgumentException("Unsupported map type " + type.getName());
        }
        Type valueType = KonfigEngine.mapValueType(genericType);
        if (valueType == null) {
            throw new IllegalArgumentException("Map properties must declare String keys and a concrete value type");
        }
        Class<?> valueClass = KonfigEngine.rawType(valueType);
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : mapping.entrySet()) {
            result.put(String.valueOf(entry.getKey()), convert(entry.getValue(), valueClass, valueType));
        }
        return result;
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

    static <T> T createInstance(Class<T> type, List<Field> fields, Map<Field, Object> resolved)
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

    private static Object defaultValue(Class<?> type) {
        return type.isPrimitive() ? Array.get(Array.newInstance(type, 1), 0) : null;
    }
}
