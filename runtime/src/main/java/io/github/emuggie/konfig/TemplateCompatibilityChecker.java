package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import io.github.emuggie.konfig.schema.TemplateCollection;
import io.github.emuggie.konfig.schema.TemplateNode;
import io.github.emuggie.konfig.schema.TemplateObject;
import io.github.emuggie.konfig.schema.TemplateScalar;
import io.github.emuggie.konfig.schema.TemplateScalarType;
import io.github.emuggie.konfig.schema.TemplateSchema;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class TemplateCompatibilityChecker {

    private TemplateCompatibilityChecker() {
    }

    static void verify(Class<?> targetClass, TemplateSchema schema) {
        if (schema.root().fields().isEmpty()) {
            return;
        }
        List<String> mismatches = new ArrayList<>();
        checkObject(schema.root(), targetClass, "", mismatches);
        if (!mismatches.isEmpty()) {
            throw new KonfigCompatibilityException(targetClass, mismatches);
        }
    }

    private static void checkObject(
            TemplateObject template, Class<?> targetType, String path, List<String> mismatches) {
        Map<String, Field> fieldsByName = new LinkedHashMap<>();
        for (Field field : KonfigEngine.propertiesOf(targetType)) {
            fieldsByName.put(field.getName(), field);
        }
        for (Map.Entry<String, TemplateNode> entry : template.fields().entrySet()) {
            String fieldName = entry.getKey();
            String fieldPath = path.isEmpty() ? fieldName : path + "." + fieldName;
            Field field = fieldsByName.get(fieldName);
            if (field == null) {
                mismatches.add("Missing property '" + fieldPath + "' on " + targetType.getName());
                continue;
            }
            checkNode(entry.getValue(), field.getType(), field.getGenericType(), fieldPath, mismatches);
        }
    }

    private static void checkNode(
            TemplateNode node, Class<?> fieldType, Type genericType, String path, List<String> mismatches) {
        switch (node) {
            case TemplateObject objectNode -> {
                if (KonfigEngine.isLeaf(fieldType)) {
                    mismatches.add("Expected object type for '" + path + "' but found " + fieldType.getName());
                    return;
                }
                checkObject(objectNode, fieldType, path, mismatches);
            }
            case TemplateCollection collectionNode -> checkCollection(collectionNode, fieldType, genericType, path, mismatches);
            case TemplateScalar scalarNode -> checkScalar(scalarNode, fieldType, path, mismatches);
        }
    }

    private static void checkCollection(
            TemplateCollection collectionNode,
            Class<?> fieldType,
            Type genericType,
            String path,
            List<String> mismatches) {
        if (fieldType.isArray()) {
            Class<?> componentType = fieldType.getComponentType();
            checkNode(collectionNode.element(), componentType, componentType, path + "[]", mismatches);
            return;
        }
        if (List.class.isAssignableFrom(fieldType)) {
            if (!fieldType.isAssignableFrom(ArrayList.class)) {
                mismatches.add("Unsupported list type " + fieldType.getName() + " at '" + path + "'");
                return;
            }
            if (!(genericType instanceof ParameterizedType parameterizedType)
                    || !(parameterizedType.getActualTypeArguments()[0] instanceof Class<?> elementType)) {
                mismatches.add("List property '" + path + "' must declare a concrete element type");
                return;
            }
            checkNode(collectionNode.element(), elementType, elementType, path + "[]", mismatches);
            return;
        }
        mismatches.add("Expected array or List for '" + path + "' but found " + fieldType.getName());
    }

    private static void checkScalar(
            TemplateScalar scalar, Class<?> fieldType, String path, List<String> mismatches) {
        if (!KonfigEngine.isLeaf(fieldType) || fieldType.isArray() || List.class.isAssignableFrom(fieldType)) {
            mismatches.add("Expected scalar type for '" + path + "' but found " + fieldType.getName());
            return;
        }
        if (!isScalarCompatible(scalar.type(), scalar.sampleValue(), fieldType)) {
            mismatches.add("Incompatible type at '" + path + "': template=" + scalar.type()
                    + ", target=" + fieldType.getName());
        }
    }

    private static boolean isScalarCompatible(
            TemplateScalarType templateType, Object sampleValue, Class<?> fieldType) {
        if (fieldType == String.class || fieldType == CharSequence.class || fieldType == Object.class) {
            return true;
        }
        return switch (templateType) {
            case BOOLEAN -> fieldType == boolean.class || fieldType == Boolean.class;
            case INT -> isIntegerTarget(fieldType) || isFloatingTarget(fieldType) || isArbitraryNumberTarget(fieldType);
            case LONG -> fieldType == long.class
                    || fieldType == Long.class
                    || isFloatingTarget(fieldType)
                    || isArbitraryNumberTarget(fieldType);
            case DOUBLE -> isFloatingTarget(fieldType) || fieldType == BigDecimal.class;
            case BIG_INTEGER -> isArbitraryNumberTarget(fieldType);
            case BIG_DECIMAL -> fieldType == BigDecimal.class;
            case DATE_TIME -> fieldType == LocalDateTime.class || fieldType == Instant.class;
            case DATE -> fieldType == LocalDate.class || fieldType == LocalDateTime.class;
            case TIME -> fieldType == LocalTime.class;
            case INSTANT -> fieldType == Instant.class || fieldType == LocalDateTime.class;
            case STRING -> isStringCompatibleTarget(sampleValue, fieldType);
            case UNKNOWN -> !fieldType.isPrimitive();
        };
    }

    private static boolean isIntegerTarget(Class<?> fieldType) {
        return fieldType == byte.class
                || fieldType == Byte.class
                || fieldType == short.class
                || fieldType == Short.class
                || fieldType == int.class
                || fieldType == Integer.class
                || fieldType == long.class
                || fieldType == Long.class;
    }

    private static boolean isFloatingTarget(Class<?> fieldType) {
        return fieldType == float.class
                || fieldType == Float.class
                || fieldType == double.class
                || fieldType == Double.class;
    }

    private static boolean isArbitraryNumberTarget(Class<?> fieldType) {
        return fieldType == BigInteger.class || fieldType == BigDecimal.class;
    }

    private static boolean isStringCompatibleTarget(Object sampleValue, Class<?> fieldType) {
        if (fieldType.isEnum()) {
            return true;
        }
        if (fieldType == char.class || fieldType == Character.class) {
            return sampleValue instanceof String text && text.length() == 1;
        }
        if (!(sampleValue instanceof String text)) {
            return false;
        }
        try {
            if (fieldType == LocalDateTime.class) {
                LocalDateTime.parse(text);
                return true;
            }
            if (fieldType == LocalDate.class) {
                LocalDate.parse(text);
                return true;
            }
            if (fieldType == LocalTime.class) {
                LocalTime.parse(text);
                return true;
            }
            if (fieldType == Instant.class) {
                Instant.parse(text);
                return true;
            }
        } catch (RuntimeException exception) {
            return false;
        }
        return false;
    }
}
