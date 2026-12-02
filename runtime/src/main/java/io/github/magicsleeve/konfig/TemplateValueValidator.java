package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.schema.TemplateCollection;
import io.github.magicsleeve.konfig.schema.TemplateMap;
import io.github.magicsleeve.konfig.schema.TemplateNode;
import io.github.magicsleeve.konfig.schema.TemplateObject;
import io.github.magicsleeve.konfig.schema.TemplateScalar;
import io.github.magicsleeve.konfig.schema.TemplateScalarType;
import io.github.magicsleeve.konfig.schema.TemplateSchema;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class TemplateValueValidator {

    record Exemptions(Set<String> customKeys) {
    }

    private TemplateValueValidator() {
    }

    static void validate(TemplateSchema schema, String format, String key, Object value, Exemptions exemptions) {
        if (schema.isEmpty() || within(key, exemptions.customKeys())) {
            return;
        }
        TemplateObject root = schema.formatRoots().getOrDefault(format, new TemplateObject(Map.of()));
        TemplatePath resolved = TemplatePath.resolve(root, key);
        if (resolved != null) {
            validateValue(schema, format, resolved.node(), key, value, exemptions);
            return;
        }
        List<String> otherFormats = new ArrayList<>();
        schema.formatRoots().forEach((otherFormat, otherRoot) -> {
            if (!otherFormat.equals(format) && TemplatePath.resolve(otherRoot, key) != null) {
                otherFormats.add(otherFormat);
            }
        });
        throw invalid(key, format, otherFormats.isEmpty()
                ? "key is not declared by the template"
                : "template format for this key is " + otherFormats);
    }

    static void validateEnvironment(TemplateSchema schema, String name, String value) {
        if (schema.isEmpty()) {
            return;
        }
        TemplateScalar scalar = schema.environmentVariables().get(name);
        if (scalar == null) {
            throw invalid(name, TemplateSchemaParser.ENV, "environment variable is not declared by a .env template");
        }
        if (!matches(scalar.type(), value)) {
            throw invalid(name, TemplateSchemaParser.ENV, "expected " + scalar.typeName() + " but got " + valueType(value));
        }
    }

    private static boolean within(String key, Set<String> prefixes) {
        return prefixes.stream().anyMatch(prefix -> key.equals(prefix) || key.startsWith(prefix + "."));
    }

    private static void validateValue(
            TemplateSchema schema,
            String format,
            TemplateNode node,
            String key,
            Object value,
            Exemptions exemptions) {
        if (value == null) {
            return;
        }
        switch (node) {
            case TemplateObject object -> {
                if (!(value instanceof Map<?, ?> mapping)) {
                    throw invalid(key, format, "expected an object");
                }
                for (Map.Entry<?, ?> entry : mapping.entrySet()) {
                    if (!(entry.getKey() instanceof String name) || !object.fields().containsKey(name)) {
                        throw invalid(key + "." + entry.getKey(), format, "key is not declared by the template");
                    }
                    validate(schema, format, key + "." + name, entry.getValue(), exemptions);
                }
            }
            case TemplateMap map -> {
                if (!(value instanceof Map<?, ?> mapping)) {
                    throw invalid(key, format, "expected a map");
                }
                for (Map.Entry<?, ?> entry : mapping.entrySet()) {
                    validateValue(schema, format, map.value(), key + "." + entry.getKey(), entry.getValue(), exemptions);
                }
            }
            case TemplateCollection collection -> {
                if (!(value instanceof List<?> items)) {
                    throw invalid(key, format, "expected a list");
                }
                for (int index = 0; index < items.size(); index++) {
                    validateValue(schema, format, collection.element(), key + "." + index, items.get(index), exemptions);
                }
            }
            case TemplateScalar scalar -> {
                if (!matches(scalar.type(), value)) {
                    throw invalid(key, format, "expected " + scalar.typeName() + " but got " + valueType(value));
                }
            }
        }
    }

    private static boolean matches(TemplateScalarType type, Object value) {
        if (value == null) {
            return true;
        }
        String text = value instanceof CharSequence ? value.toString().trim() : null;
        try {
            return switch (type) {
                case STRING -> value instanceof CharSequence || value instanceof Character;
                case BOOLEAN -> value instanceof Boolean
                        || (text != null && (text.equalsIgnoreCase("true") || text.equalsIgnoreCase("false")));
                case INT -> value instanceof Byte || value instanceof Short || value instanceof Integer
                        || (value instanceof Number number && isExactInteger(number, Integer.MIN_VALUE, Integer.MAX_VALUE))
                        || (text != null && parsesInt(text));
                case LONG -> value instanceof Byte || value instanceof Short || value instanceof Integer
                        || value instanceof Long || (value instanceof Number number
                                && isExactInteger(number, Long.MIN_VALUE, Long.MAX_VALUE))
                        || (text != null && parsesLong(text));
                case DOUBLE -> value instanceof Number || (text != null && parsesDouble(text));
                case BIG_INTEGER -> value instanceof BigInteger || (value instanceof Number number
                                && isExactInteger(number, Long.MIN_VALUE, Long.MAX_VALUE))
                        || (text != null && parsesBigInteger(text));
                case BIG_DECIMAL -> value instanceof BigDecimal || value instanceof Number
                        || (text != null && parsesBigDecimal(text));
                case DATE_TIME -> value instanceof LocalDateTime || (text != null && parsesDateTime(text));
                case DATE -> value instanceof LocalDate || (text != null && parsesDate(text));
                case TIME -> value instanceof LocalTime || (text != null && parsesTime(text));
                case INSTANT -> value instanceof Instant || (text != null && parsesInstant(text));
            };
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static boolean isExactInteger(Number value, long minimum, long maximum) {
        try {
            BigDecimal decimal = new BigDecimal(value.toString());
            BigInteger integer = decimal.toBigIntegerExact();
            return integer.compareTo(BigInteger.valueOf(minimum)) >= 0
                    && integer.compareTo(BigInteger.valueOf(maximum)) <= 0;
        } catch (NumberFormatException | ArithmeticException exception) {
            return false;
        }
    }

    private static boolean parsesInt(String value) {
        Integer.parseInt(value);
        return true;
    }

    private static boolean parsesLong(String value) {
        Long.parseLong(value);
        return true;
    }

    private static boolean parsesDouble(String value) {
        Double.parseDouble(value);
        return true;
    }

    private static boolean parsesBigInteger(String value) {
        new BigInteger(value);
        return true;
    }

    private static boolean parsesBigDecimal(String value) {
        new BigDecimal(value);
        return true;
    }

    private static boolean parsesDateTime(String value) {
        LocalDateTime.parse(value);
        return true;
    }

    private static boolean parsesDate(String value) {
        LocalDate.parse(value);
        return true;
    }

    private static boolean parsesTime(String value) {
        LocalTime.parse(value);
        return true;
    }

    private static boolean parsesInstant(String value) {
        Instant.parse(value);
        return true;
    }

    private static String valueType(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Map<?, ?>) {
            return "object";
        }
        if (value instanceof List<?>) {
            return "list";
        }
        return value.getClass().getSimpleName();
    }

    private static IllegalArgumentException invalid(String path, String sourceFormat, String reason) {
        return new IllegalArgumentException(
                "Invalid " + sourceFormat + " value at key '" + path + "': " + reason);
    }
}
