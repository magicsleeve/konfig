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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class TemplateCompatibilityChecker {

    private TemplateCompatibilityChecker() {
    }

    static void verify(Class<?> targetClass, TemplateSchema schema, KonfigEngine engine) {
        List<String> mismatches = new ArrayList<>();
        Set<String> boundKeys = new HashSet<>();
        checkAnnotations(targetClass, "", schema, engine, boundKeys, new HashSet<>(), mismatches);
        if (!schema.isEmpty()) {
            checkObject(schema.root(), targetClass, "", schema, boundKeys, mismatches);
        }
        if (!mismatches.isEmpty()) {
            throw new KonfigCompatibilityException(targetClass, mismatches);
        }
    }

    static void verifyNoDuplicateKeys(TemplateSchema schema, String owner) {
        if (schema.duplicateKeys().isEmpty()) {
            return;
        }
        List<String> messages = new ArrayList<>();
        schema.duplicateKeys().forEach((key, templates) -> messages.add(duplicateMessage(key, templates)));
        throw new IllegalArgumentException("Duplicate template keys in " + owner + ": " + String.join("; ", messages));
    }

    private static String duplicateMessage(String key, List<String> templates) {
        return "Key '" + key + "' is declared in multiple templates " + templates;
    }

    private static void checkAnnotations(
            Class<?> type,
            String propertyName,
            TemplateSchema schema,
            KonfigEngine engine,
            Set<String> boundKeys,
            Set<Class<?>> visiting,
            List<String> mismatches) {
        if (!visiting.add(type)) {
            return;
        }
        for (Field field : KonfigEngine.propertiesOf(type)) {
            String fieldName = type.getName() + "." + field.getName();
            FieldKey key;
            try {
                key = FieldKey.of(field);
            } catch (IllegalArgumentException exception) {
                mismatches.add(exception.getMessage());
                continue;
            }
            if (key == null) {
                if (KonfigEngine.isCollectionField(field)) {
                    Class<?> elementType = KonfigEngine.collectionElementType(field);
                    if (elementType != null && hasKeyAnnotations(elementType, new HashSet<>())) {
                        mismatches.add("Key annotations are not supported inside collection element type "
                                + elementType.getName() + " of " + fieldName);
                    }
                } else if (!KonfigEngine.isLeaf(field.getType())) {
                    String childName = propertyName.isEmpty() ? field.getName() : propertyName + "." + field.getName();
                    checkAnnotations(field.getType(), childName, schema, engine, boundKeys, visiting, mismatches);
                }
                continue;
            }
            if (!KonfigEngine.isLeaf(field.getType())) {
                mismatches.add("Key annotation on " + fieldName + " must be placed on a value field, not an object");
                continue;
            }
            if (schema.isEmpty()) {
                continue;
            }
            if (key.environment()) {
                TemplateScalar scalar = schema.environmentVariables().get(key.name());
                if (scalar == null) {
                    mismatches.add("Environment variable '" + key.name() + "' of " + fieldName
                            + " is not declared by a .env template");
                } else {
                    boundKeys.add(engine.toEnvironmentPropertyName(key.name()));
                    checkNode(scalar, field.getType(), field.getGenericType(), key.name(), schema, boundKeys,
                            mismatches);
                }
                continue;
            }
            String templateKey = key.templateKey(engine.toTemplateKey(key.format(), propertyName));
            TemplatePath resolved = TemplatePath.resolve(schema.rawFormatRoots().get(key.format()), templateKey);
            if (resolved == null) {
                mismatches.add("Key '" + templateKey + "' of " + fieldName + " is not declared by a "
                        + key.format() + " template" + declaredElsewhere(schema, key.format(), templateKey));
                continue;
            }
            if (!TemplatePath.isValue(resolved.node())) {
                mismatches.add("Key '" + templateKey + "' of " + fieldName + " must reference a value, not an object");
                continue;
            }
            boundKeys.add(engine.fromTemplateKey(key.format(), resolved.canonicalPath()));
            checkNode(resolved.node(), field.getType(), field.getGenericType(), templateKey, schema, boundKeys,
                    mismatches);
        }
        visiting.remove(type);
    }

    private static String declaredElsewhere(TemplateSchema schema, String format, String templateKey) {
        List<String> formats = new ArrayList<>();
        schema.rawFormatRoots().forEach((otherFormat, root) -> {
            if (!otherFormat.equals(format) && TemplatePath.resolve(root, templateKey) != null) {
                formats.add(otherFormat);
            }
        });
        return formats.isEmpty() ? "" : " (declared by " + formats + " templates)";
    }

    private static boolean hasKeyAnnotations(Class<?> type, Set<Class<?>> visiting) {
        if (KonfigEngine.isLeaf(type) || !visiting.add(type)) {
            return false;
        }
        for (Field field : KonfigEngine.propertiesOf(type)) {
            if (FieldKey.isAnnotated(field)) {
                return true;
            }
            Class<?> nestedType = KonfigEngine.isCollectionField(field)
                    ? KonfigEngine.collectionElementType(field)
                    : field.getType();
            if (nestedType != null && hasKeyAnnotations(nestedType, visiting)) {
                return true;
            }
        }
        return false;
    }

    private static void checkObject(
            TemplateObject template,
            Class<?> targetType,
            String path,
            TemplateSchema schema,
            Set<String> boundKeys,
            List<String> mismatches) {
        Map<String, Field> fieldsByName = new LinkedHashMap<>();
        if (targetType != null) {
            for (Field field : KonfigEngine.propertiesOf(targetType)) {
                if (!FieldKey.isAnnotated(field)) {
                    fieldsByName.put(field.getName(), field);
                }
            }
        }
        for (Map.Entry<String, TemplateNode> entry : template.fields().entrySet()) {
            String fieldName = entry.getKey();
            String fieldPath = path.isEmpty() ? fieldName : path + "." + fieldName;
            TemplateNode node = entry.getValue();
            Field field = fieldsByName.get(fieldName);
            if (field != null) {
                List<String> templates = schema.duplicateKeys().get(fieldPath);
                if (templates != null && TemplatePath.isValue(node)) {
                    mismatches.add(duplicateMessage(fieldPath, templates)
                            + "; annotate the fields bound to it with a format annotation");
                    continue;
                }
                checkNode(node, field.getType(), field.getGenericType(), fieldPath, schema, boundKeys, mismatches);
                continue;
            }
            if (TemplatePath.isValue(node) && boundKeys.contains(fieldPath)) {
                continue;
            }
            if (node instanceof TemplateObject objectNode) {
                checkObject(objectNode, null, fieldPath, schema, boundKeys, mismatches);
                continue;
            }
            mismatches.add(targetType == null
                    ? "No field is bound to template key '" + fieldPath + "'"
                    : "Missing property '" + fieldPath + "' on " + targetType.getName());
        }
    }

    private static void checkNode(
            TemplateNode node,
            Class<?> fieldType,
            Type genericType,
            String path,
            TemplateSchema schema,
            Set<String> boundKeys,
            List<String> mismatches) {
        switch (node) {
            case TemplateObject objectNode -> {
                if (KonfigEngine.isLeaf(fieldType)) {
                    mismatches.add("Expected object type for '" + path + "' but found " + fieldType.getName());
                    return;
                }
                checkObject(objectNode, fieldType, path, schema, boundKeys, mismatches);
            }
            case TemplateCollection collectionNode ->
                    checkCollection(collectionNode, fieldType, genericType, path, schema, boundKeys, mismatches);
            case TemplateScalar scalarNode -> checkScalar(scalarNode, fieldType, path, mismatches);
        }
    }

    private static void checkCollection(
            TemplateCollection collectionNode,
            Class<?> fieldType,
            Type genericType,
            String path,
            TemplateSchema schema,
            Set<String> boundKeys,
            List<String> mismatches) {
        if (fieldType.isArray()) {
            Class<?> componentType = fieldType.getComponentType();
            checkNode(collectionNode.element(), componentType, componentType, path + "[]", schema, boundKeys,
                    mismatches);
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
            checkNode(collectionNode.element(), elementType, elementType, path + "[]", schema, boundKeys, mismatches);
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
