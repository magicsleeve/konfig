package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.TemplateCollection;
import io.github.emuggie.konfig.schema.TemplateNode;
import io.github.emuggie.konfig.schema.TemplateObject;
import io.github.emuggie.konfig.schema.TemplateScalar;
import io.github.emuggie.konfig.schema.TemplateScalarType;
import io.github.emuggie.konfig.schema.TemplateSchema;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

final class TemplateValueValidator {

    private TemplateValueValidator() {
    }

    static void validate(TemplateSchema schema, String path, Object value, String sourceFormat) {
        if (schema.root().fields().isEmpty()) {
            return;
        }
        String[] segments = path.split("\\.");
        TemplateNode node = schema.root();
        StringBuilder canonicalPath = new StringBuilder();
        for (String segment : segments) {
            if (node instanceof TemplateObject object) {
                node = object.fields().get(segment);
                if (node == null) {
                    throw invalid(path, sourceFormat, "key is not declared by the template");
                }
                appendPath(canonicalPath, segment);
            } else if (node instanceof TemplateCollection collection && isIndex(segment)) {
                node = collection.element();
                appendPath(canonicalPath, "[]");
            } else {
                throw invalid(path, sourceFormat, "key does not match the template structure");
            }
        }
        validateValue(schema, node, value, path, canonicalPath.toString(), sourceFormat);
    }

    private static void validateValue(
            TemplateSchema schema,
            TemplateNode node,
            Object value,
            String path,
            String canonicalPath,
            String sourceFormat) {
        if (node instanceof TemplateObject object) {
            if (!(value instanceof Map<?, ?> mapping)) {
                throw invalid(path, sourceFormat, "expected an object");
            }
            for (Map.Entry<?, ?> entry : mapping.entrySet()) {
                if (!(entry.getKey() instanceof String key) || !object.fields().containsKey(key)) {
                    throw invalid(path + "." + entry.getKey(), sourceFormat, "key is not declared by the template");
                }
                validate(schema, path + "." + key, entry.getValue(), sourceFormat);
            }
            return;
        }
        if (node instanceof TemplateCollection collection) {
            validateFormat(schema, canonicalPath, path, sourceFormat);
            if (!(value instanceof List<?> items)) {
                throw invalid(path, sourceFormat, "expected a list");
            }
            for (int index = 0; index < items.size(); index++) {
                validate(schema, path + "." + index, items.get(index), sourceFormat);
            }
            return;
        }
        validateFormat(schema, canonicalPath, path, sourceFormat);
        TemplateScalar scalar = (TemplateScalar) node;
        if (!matches(scalar.type(), value)) {
            throw invalid(path, sourceFormat, "expected " + scalar.type() + " but got " + valueType(value));
        }
    }

    private static void validateFormat(TemplateSchema schema, String canonicalPath, String path, String sourceFormat) {
        var allowedFormats = schema.sourceFormats().get(canonicalPath);
        if (allowedFormats != null && !allowedFormats.isEmpty() && !allowedFormats.contains(sourceFormat)) {
            throw invalid(path, sourceFormat, "template format for this key is " + allowedFormats);
        }
    }

    private static void appendPath(StringBuilder path, String segment) {
        if (!path.isEmpty() && !"[]".equals(segment)) {
            path.append('.');
        }
        path.append(segment);
    }

    private static boolean matches(TemplateScalarType type, Object value) {
        if (type == TemplateScalarType.UNKNOWN) {
            return true;
        }
        if (value == null) {
            return false;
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
                case BIG_INTEGER -> value instanceof BigInteger
                        || (text != null && parsesBigInteger(text));
                case BIG_DECIMAL -> value instanceof BigDecimal || value instanceof Number
                        || (text != null && parsesBigDecimal(text));
                case DATE_TIME -> value instanceof LocalDateTime || value instanceof Instant
                        || (text != null && parsesDateTime(text));
                case DATE -> value instanceof LocalDate || (text != null && parsesDate(text));
                case TIME -> value instanceof LocalTime || (text != null && parsesTime(text));
                case INSTANT -> value instanceof Instant || value instanceof LocalDateTime
                        || (text != null && parsesInstant(text));
                case UNKNOWN -> true;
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
        try {
            LocalDateTime.parse(value);
            return true;
        } catch (RuntimeException ignored) {
            Instant.parse(value);
            return true;
        }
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

    private static boolean isIndex(String segment) {
        return !segment.isEmpty() && segment.chars().allMatch(Character::isDigit);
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
