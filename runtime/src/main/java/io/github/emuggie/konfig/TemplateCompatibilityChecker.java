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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

final class TemplateCompatibilityChecker {

    private TemplateCompatibilityChecker() {
    }

    static void verify(Class<?> targetClass, TemplateSchema schema, KonfigEngine engine) {
        List<String> mismatches = new ArrayList<>();
        checkStructure(targetClass, new HashSet<>(), mismatches);
        if (mismatches.isEmpty() && !schema.isEmpty()) {
            Coverage coverage = new Coverage();
            for (KonfigEngine.Binding binding : engine.bindings(targetClass, schema)) {
                checkBinding(binding, schema, engine, coverage, mismatches);
            }
            checkCoverage(targetClass, schema, coverage, mismatches);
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

    private static final class Coverage {

        private final Map<String, Set<String>> keys = new LinkedHashMap<>();
        private final Map<String, Set<String>> prefixes = new LinkedHashMap<>();

        void key(String format, String key) {
            keys.computeIfAbsent(format, ignored -> new LinkedHashSet<>()).add(key);
        }

        void prefix(String format, String key) {
            prefixes.computeIfAbsent(format, ignored -> new LinkedHashSet<>()).add(key);
        }

        boolean covers(String format, String key) {
            if (keys.getOrDefault(format, Set.of()).contains(key)) {
                return true;
            }
            return prefixes.getOrDefault(format, Set.of()).stream()
                    .anyMatch(prefix -> key.equals(prefix) || key.startsWith(prefix + "."));
        }
    }

    private static void checkStructure(Class<?> type, Set<Class<?>> visiting, List<String> mismatches) {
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
            if (key != null) {
                if (!key.customDeserializer() && !KonfigEngine.isLeaf(field.getType())) {
                    mismatches.add(KonfigEngine.objectAnnotationMessage(field));
                }
                continue;
            }
            if (KonfigEngine.isCollectionField(field)) {
                Class<?> elementType = KonfigEngine.collectionElementType(field);
                if (elementType != null && hasKeyAnnotations(elementType, new HashSet<>())) {
                    mismatches.add("Key annotations are not supported inside collection element type "
                            + elementType.getName() + " of " + fieldName);
                }
            } else if (!KonfigEngine.isLeaf(field.getType())) {
                checkStructure(field.getType(), visiting, mismatches);
            }
        }
        visiting.remove(type);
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

    private static void checkBinding(
            KonfigEngine.Binding binding,
            TemplateSchema schema,
            KonfigEngine engine,
            Coverage coverage,
            List<String> mismatches) {
        Field field = binding.field();
        String fieldName = field.getDeclaringClass().getName() + "." + field.getName();
        if (binding.custom()) {
            checkDeserializedType(binding.key(), field, fieldName, mismatches);
        }
        List<String> formats = new ArrayList<>();
        List<String> templates = new ArrayList<>();
        for (Map.Entry<String, String> entry : binding.keys().entrySet()) {
            if (binding.explicit() && !entry.getKey().equals(binding.key().format())) {
                continue;
            }
            String format = entry.getKey();
            if (declared(schema, format, entry.getValue())) {
                formats.add(format);
                List<String> declaring = schema.declaringTemplates(format, entry.getValue());
                templates.addAll(declaring.isEmpty() ? List.of(format) : declaring);
            }
        }
        if (binding.explicit()) {
            String format = binding.key().format();
            String key = binding.describeKey(format);
            if (formats.isEmpty()) {
                mismatches.add(KonfigEngine.ENV.equals(format)
                        ? "Environment variable '" + key + "' of " + fieldName + " is not declared by a .env template"
                        : "Key '" + key + "' of " + fieldName + " is not declared by a " + format + " template"
                                + declaredElsewhere(schema, format, key));
                return;
            }
            checkDeclaredKey(binding, format, key, schema, engine, coverage, mismatches, fieldName);
            return;
        }
        if (formats.isEmpty()) {
            return;
        }
        if (templates.size() > 1) {
            mismatches.add(duplicateMessage(binding.key(formats.getFirst()), templates)
                    + "; annotate the fields bound to it with a format annotation");
            return;
        }
        String format = formats.getFirst();
        checkDeclaredKey(binding, format, binding.key(format), schema, engine, coverage, mismatches, fieldName);
    }

    private static boolean declared(TemplateSchema schema, String format, String key) {
        if (KonfigEngine.ENV.equals(format)) {
            return schema.environmentVariables().containsKey(key);
        }
        return TemplatePath.resolve(schema.formatRoots().get(format), key) != null;
    }

    private static void checkDeclaredKey(
            KonfigEngine.Binding binding,
            String format,
            String key,
            TemplateSchema schema,
            KonfigEngine engine,
            Coverage coverage,
            List<String> mismatches,
            String fieldName) {
        Field field = binding.field();
        if (KonfigEngine.ENV.equals(format)) {
            coverage.key(format, key);
            if (!binding.custom()) {
                checkNode(schema.environmentVariables().get(key), field.getType(), field.getGenericType(), key,
                        UnaryOperator.identity(), mismatches);
            }
            return;
        }
        TemplatePath resolved = TemplatePath.resolve(schema.formatRoots().get(format), key);
        boolean objectNode = resolved.node() instanceof TemplateObject;
        if (objectNode && !binding.custom() && !KonfigEngine.isMapField(field)) {
            mismatches.add("Key '" + key + "' of " + fieldName + " must reference a value, not an object");
            return;
        }
        if (objectNode) {
            coverage.prefix(format, resolved.canonicalPath());
        } else {
            coverage.key(format, resolved.canonicalPath());
        }
        if (!binding.custom()) {
            UnaryOperator<String> namer = name -> engine.toTemplateKey(format, name);
            checkNode(resolved.node(), field.getType(), field.getGenericType(), key, namer, mismatches);
        }
    }

    private static void checkCoverage(
            Class<?> targetClass, TemplateSchema schema, Coverage coverage, List<String> mismatches) {
        schema.declarations().forEach((format, keys) -> keys.keySet().forEach(key -> {
            if (!coverage.covers(format, key)) {
                mismatches.add("Missing property for " + format + " template key '" + key + "' on "
                        + targetClass.getName());
            }
        }));
    }

    private static void checkDeserializedType(FieldKey key, Field field, String fieldName, List<String> mismatches) {
        Class<?> deserializedType = KonfigEngine.rawType(key.deserializedType());
        if (deserializedType == null || deserializedType == Object.class) {
            return;
        }
        if (!KonfigEngine.boxed(field.getType()).isAssignableFrom(KonfigEngine.boxed(deserializedType))) {
            mismatches.add("Deserializer " + key.deserializer().getName() + " produces " + deserializedType.getName()
                    + " but " + fieldName + " is " + field.getType().getName());
        }
    }

    private static String declaredElsewhere(TemplateSchema schema, String format, String key) {
        List<String> formats = new ArrayList<>();
        schema.formatRoots().forEach((otherFormat, root) -> {
            if (!otherFormat.equals(format) && TemplatePath.resolve(root, key) != null) {
                formats.add(otherFormat);
            }
        });
        return formats.isEmpty() ? "" : " (declared by " + formats + " templates)";
    }

    private static void checkNode(
            TemplateNode node,
            Class<?> fieldType,
            Type genericType,
            String path,
            UnaryOperator<String> namer,
            List<String> mismatches) {
        switch (node) {
            case TemplateObject objectNode -> {
                if (java.util.Map.class.isAssignableFrom(fieldType)) {
                    checkMap(objectNode, genericType, path, namer, mismatches);
                } else if (KonfigEngine.isLeaf(fieldType)) {
                    mismatches.add("Expected object type for '" + path + "' but found " + fieldType.getName());
                } else {
                    checkObject(objectNode, fieldType, path, namer, mismatches);
                }
            }
            case TemplateCollection collectionNode ->
                    checkCollection(collectionNode, fieldType, genericType, path, namer, mismatches);
            case TemplateScalar scalarNode -> checkScalar(scalarNode, fieldType, path, mismatches);
        }
    }

    private static void checkObject(
            TemplateObject template, Class<?> type, String path, UnaryOperator<String> namer, List<String> mismatches) {
        Map<String, Field> fieldsByKey = new LinkedHashMap<>();
        for (Field field : KonfigEngine.propertiesOf(type)) {
            FieldKey key = FieldKey.of(field);
            fieldsByKey.put(key != null && key.namedExplicitly() ? key.name() : namer.apply(field.getName()), field);
        }
        template.fields().forEach((name, node) -> {
            String fieldPath = path + "." + name;
            Field field = fieldsByKey.get(name);
            if (field == null) {
                mismatches.add("Missing property '" + fieldPath + "' on " + type.getName());
            } else {
                checkNode(node, field.getType(), field.getGenericType(), fieldPath, namer, mismatches);
            }
        });
    }

    private static void checkMap(
            TemplateObject mapNode, Type genericType, String path, UnaryOperator<String> namer, List<String> mismatches) {
        Type valueType = KonfigEngine.mapValueType(genericType);
        if (valueType == null) {
            mismatches.add("Map property '" + path + "' must declare String keys and a concrete value type");
            return;
        }
        Class<?> valueClass = KonfigEngine.rawType(valueType);
        mapNode.fields().forEach((key, node) ->
                checkNode(node, valueClass, valueType, path + "." + key, namer, mismatches));
    }

    private static void checkCollection(
            TemplateCollection collectionNode,
            Class<?> fieldType,
            Type genericType,
            String path,
            UnaryOperator<String> namer,
            List<String> mismatches) {
        if (fieldType.isArray()) {
            Class<?> componentType = fieldType.getComponentType();
            checkNode(collectionNode.element(), componentType, componentType, path + "[]", namer, mismatches);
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
            checkNode(collectionNode.element(), elementType, elementType, path + "[]", namer, mismatches);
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
