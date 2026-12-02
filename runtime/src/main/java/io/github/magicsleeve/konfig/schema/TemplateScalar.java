package io.github.magicsleeve.konfig.schema;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record TemplateScalar(String typeName, boolean nullable, String defaultValue) implements TemplateNode {

    private static final Map<String, Class<?>> TYPES = types();

    public TemplateScalar {
        Objects.requireNonNull(typeName, "typeName");
        if (!TYPES.containsKey(typeName)) {
            throw new IllegalArgumentException("Unknown template type '" + typeName + "'; use one of " + names());
        }
        if (nullable && TYPES.get(typeName).isPrimitive()) {
            throw new IllegalArgumentException("Primitive type '" + typeName + "' cannot be nullable; use its wrapper type");
        }
        if (nullable && defaultValue != null) {
            throw new IllegalArgumentException("Type '" + typeName + "' cannot declare both a default value and '?'");
        }
        if (defaultValue != null) {
            parse(TYPES.get(typeName), defaultValue);
        }
    }

    public TemplateScalar(String typeName) {
        this(typeName, false, null);
    }

    public boolean required() {
        return !nullable && defaultValue == null;
    }

    public Object parsedDefault() {
        return defaultValue == null ? null : parse(javaType(), defaultValue);
    }

    private static Object parse(Class<?> type, String text) {
        try {
            if (type == int.class || type == Integer.class) {
                return Integer.valueOf(text.trim());
            }
            if (type == long.class || type == Long.class) {
                return Long.valueOf(text.trim());
            }
            if (type == double.class || type == Double.class) {
                return Double.valueOf(text.trim());
            }
            if (type == boolean.class || type == Boolean.class) {
                String value = text.trim();
                if (!value.equals("true") && !value.equals("false")) {
                    throw new IllegalArgumentException("expected true or false");
                }
                return Boolean.valueOf(value);
            }
            if (type == BigInteger.class) {
                return new BigInteger(text.trim());
            }
            if (type == BigDecimal.class) {
                return new BigDecimal(text.trim());
            }
            if (type == LocalDate.class) {
                return LocalDate.parse(text.trim());
            }
            if (type == LocalDateTime.class) {
                return LocalDateTime.parse(text.trim());
            }
            if (type == LocalTime.class) {
                return LocalTime.parse(text.trim());
            }
            if (type == Instant.class) {
                return Instant.parse(text.trim());
            }
            return text;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Default value '" + text + "' is not a valid " + type.getSimpleName(),
                    exception);
        }
    }

    public static boolean isTypeName(String value) {
        return TYPES.containsKey(value);
    }

    public static Set<String> names() {
        return TYPES.keySet();
    }

    public Class<?> javaType() {
        return TYPES.get(typeName);
    }

    public boolean primitive() {
        return javaType().isPrimitive();
    }

    public TemplateScalarType type() {
        Class<?> type = javaType();
        if (type == int.class || type == Integer.class) {
            return TemplateScalarType.INT;
        }
        if (type == long.class || type == Long.class) {
            return TemplateScalarType.LONG;
        }
        if (type == double.class || type == Double.class) {
            return TemplateScalarType.DOUBLE;
        }
        if (type == boolean.class || type == Boolean.class) {
            return TemplateScalarType.BOOLEAN;
        }
        if (type == BigInteger.class) {
            return TemplateScalarType.BIG_INTEGER;
        }
        if (type == BigDecimal.class) {
            return TemplateScalarType.BIG_DECIMAL;
        }
        if (type == LocalDate.class) {
            return TemplateScalarType.DATE;
        }
        if (type == LocalDateTime.class) {
            return TemplateScalarType.DATE_TIME;
        }
        if (type == LocalTime.class) {
            return TemplateScalarType.TIME;
        }
        if (type == Instant.class) {
            return TemplateScalarType.INSTANT;
        }
        return TemplateScalarType.STRING;
    }

    private static Map<String, Class<?>> types() {
        Map<String, Class<?>> types = new LinkedHashMap<>();
        types.put("int", int.class);
        types.put("Integer", Integer.class);
        types.put("long", long.class);
        types.put("Long", Long.class);
        types.put("double", double.class);
        types.put("Double", Double.class);
        types.put("boolean", boolean.class);
        types.put("Boolean", Boolean.class);
        types.put("String", String.class);
        types.put("BigInteger", BigInteger.class);
        types.put("BigDecimal", BigDecimal.class);
        types.put("LocalDate", LocalDate.class);
        types.put("LocalDateTime", LocalDateTime.class);
        types.put("LocalTime", LocalTime.class);
        types.put("Instant", Instant.class);
        return Collections.unmodifiableMap(types);
    }
}
