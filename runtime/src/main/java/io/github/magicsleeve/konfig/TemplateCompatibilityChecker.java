package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.schema.KonfigCompatibilityException;
import io.github.magicsleeve.konfig.schema.TemplateCollection;
import io.github.magicsleeve.konfig.schema.TemplateMap;
import io.github.magicsleeve.konfig.schema.TemplateNode;
import io.github.magicsleeve.konfig.schema.TemplateObject;
import io.github.magicsleeve.konfig.schema.TemplateScalar;
import io.github.magicsleeve.konfig.schema.TemplateSchema;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
            Claims claims = new Claims();
            for (KonfigEngine.Binding binding : engine.bindings(targetClass, schema)) {
                checkBinding(binding, schema, engine, claims, mismatches);
            }
            checkCoverage(targetClass, schema, claims, mismatches);
        }
        if (!mismatches.isEmpty()) {
            throw new KonfigCompatibilityException(targetClass, mismatches);
        }
    }

    private record Claim(String path, boolean subtree, boolean deserialized, String field) {
    }

    private static final class Claims {

        private final Map<String, List<Claim>> claims = new LinkedHashMap<>();

        String claim(String format, Claim claim) {
            List<Claim> existing = claims.computeIfAbsent(format, ignored -> new ArrayList<>());
            for (Claim other : existing) {
                if (other.path().equals(claim.path())) {
                    return "Template key '" + claim.path() + "' in " + format + " templates is bound to both "
                            + other.field() + " and " + claim.field();
                }
                if (other.subtree() && claim.path().startsWith(other.path() + ".")) {
                    return "Template key '" + claim.path() + "' of " + claim.field() + " is inside '" + other.path()
                            + "', which " + other.field() + " already reads"
                            + (other.deserialized() ? " with its deserializer" : "");
                }
                if (claim.subtree() && other.path().startsWith(claim.path() + ".")) {
                    return "Template key '" + other.path() + "' of " + other.field() + " is inside '" + claim.path()
                            + "', which " + claim.field() + " already reads"
                            + (claim.deserialized() ? " with its deserializer" : "");
                }
            }
            existing.add(claim);
            return null;
        }

        boolean covers(String format, String key) {
            return claims.getOrDefault(format, List.of()).stream().anyMatch(claim -> claim.path().equals(key)
                    || (claim.subtree() && key.startsWith(claim.path() + ".")));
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
            Claims claims,
            List<String> mismatches) {
        Field field = binding.field();
        String fieldName = field.getDeclaringClass().getName() + "." + field.getName();
        if (binding.custom()) {
            checkDeserializedType(binding.key(), field, fieldName, mismatches);
        }
        String format;
        if (binding.explicit()) {
            format = binding.key().format();
            String key = binding.key(format);
            if (key == null || !KonfigEngine.declares(schema, format, key)) {
                String described = binding.describeKey(format);
                mismatches.add(KonfigEngine.ENV.equals(format)
                        ? "Environment variable '" + described + "' of " + fieldName + " is not declared by a .env template"
                        : "Key '" + described + "' of " + fieldName + " is not declared by a " + format + " template"
                                + declaredElsewhere(schema, format, described));
                return;
            }
        } else {
            List<String> formats = new ArrayList<>();
            binding.keys().forEach((candidate, key) -> {
                if (KonfigEngine.declares(schema, candidate, key)) {
                    formats.add(candidate);
                }
            });
            if (formats.isEmpty()) {
                mismatches.add("Property " + fieldName + " has no template key; declare '"
                        + binding.propertyPath() + "' in a template or mark the field transient");
                return;
            }
            if (formats.size() > 1) {
                mismatches.add("Property " + fieldName + " is declared by " + formats
                        + " templates; annotate it with a format annotation");
                return;
            }
            format = formats.getFirst();
        }
        String key = binding.key(format);
        if (KonfigEngine.ENV.equals(format)) {
            addClaim(claims, format, new Claim(key, false, false, fieldName), mismatches);
            if (!binding.custom()) {
                checkNode(schema.environmentVariables().get(key), field.getType(), field.getGenericType(), key,
                        UnaryOperator.identity(), false, mismatches);
            }
            return;
        }
        TemplatePath resolved = TemplatePath.resolve(schema.formatRoots().get(format), key);
        boolean subtree = !(resolved.node() instanceof TemplateScalar);
        addClaim(claims, format, new Claim(resolved.canonicalPath(), subtree, binding.custom(), fieldName), mismatches);
        if (!binding.custom()) {
            UnaryOperator<String> namer = name -> engine.toTemplateKey(format, name);
            checkNode(resolved.node(), field.getType(), field.getGenericType(), key, namer, false, mismatches);
        }
    }

    private static void addClaim(Claims claims, String format, Claim claim, List<String> mismatches) {
        String conflict = claims.claim(format, claim);
        if (conflict != null) {
            mismatches.add(conflict);
        }
    }

    private static void checkCoverage(
            Class<?> targetClass, TemplateSchema schema, Claims claims, List<String> mismatches) {
        schema.declarations().forEach((format, keys) -> keys.forEach((key, templates) -> {
            if (!claims.covers(format, key)) {
                mismatches.add("Template key '" + key + "' of " + format + " template " + templates
                        + " is not bound to any property of " + targetClass.getName());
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
            boolean typeArgument,
            List<String> mismatches) {
        switch (node) {
            case TemplateScalar scalar -> checkScalar(scalar, fieldType, path, typeArgument, mismatches);
            case TemplateCollection collection ->
                    checkCollection(collection, fieldType, genericType, path, namer, mismatches);
            case TemplateMap map -> checkMap(map, fieldType, genericType, path, namer, mismatches);
            case TemplateObject object -> {
                if (Map.class.isAssignableFrom(fieldType)) {
                    mismatches.add("Map property '" + path + "' must be declared as Map<String, T> or with "
                            + TemplateMap.KEY + " in the template");
                } else if (KonfigEngine.isLeaf(fieldType)) {
                    mismatches.add("Expected object type for '" + path + "' but found " + fieldType.getName());
                } else {
                    checkObject(object, fieldType, path, namer, mismatches);
                }
            }
        }
    }

    private static void checkScalar(
            TemplateScalar scalar, Class<?> fieldType, String path, boolean typeArgument, List<String> mismatches) {
        Class<?> templateType = scalar.javaType();
        boolean compatible = typeArgument
                ? KonfigEngine.boxed(fieldType) == KonfigEngine.boxed(templateType)
                : fieldType == templateType;
        if (!compatible && !(fieldType.isEnum() && templateType == String.class)) {
            mismatches.add("Incompatible type at '" + path + "': template=" + scalar.typeName()
                    + ", property=" + fieldType.getName());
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
            Field field = fieldsByKey.remove(name);
            if (field == null) {
                mismatches.add("Template key '" + fieldPath + "' is not bound to any property of " + type.getName());
            } else {
                checkNode(node, field.getType(), field.getGenericType(), fieldPath, namer, false, mismatches);
            }
        });
        fieldsByKey.forEach((name, field) -> mismatches.add("Property " + type.getName() + "." + field.getName()
                + " has no template key '" + path + "." + name + "'; declare it or mark the field transient"));
    }

    private static void checkMap(
            TemplateMap map, Class<?> fieldType, Type genericType, String path, UnaryOperator<String> namer,
            List<String> mismatches) {
        if (!Map.class.isAssignableFrom(fieldType)) {
            mismatches.add("Expected Map for '" + path + "' but found " + fieldType.getName());
            return;
        }
        Type valueType = KonfigEngine.mapValueType(genericType);
        if (valueType == null) {
            mismatches.add("Map property '" + path + "' must declare String keys and a concrete value type");
            return;
        }
        checkNode(map.value(), KonfigEngine.rawType(valueType), valueType, path + "." + TemplateMap.KEY, namer, true,
                mismatches);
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
            checkNode(collectionNode.element(), componentType, componentType, path + "[]", namer, false, mismatches);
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
            checkNode(collectionNode.element(), elementType, elementType, path + "[]", namer, true, mismatches);
            return;
        }
        mismatches.add("Expected array or List for '" + path + "' but found " + fieldType.getName());
    }
}
