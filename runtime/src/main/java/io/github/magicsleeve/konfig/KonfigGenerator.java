package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.schema.TemplateCollection;
import io.github.magicsleeve.konfig.schema.TemplateMap;
import io.github.magicsleeve.konfig.schema.TemplateNode;
import io.github.magicsleeve.konfig.schema.TemplateObject;
import io.github.magicsleeve.konfig.schema.TemplateScalar;
import io.github.magicsleeve.konfig.schema.TemplateSchema;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.lang.model.SourceVersion;

public final class KonfigGenerator {

    private static final Set<String> OBJECT_METHOD_NAMES =
            Set.of("getClass", "hashCode", "toString", "notify", "notifyAll", "wait", "clone", "finalize");

    private final Path outputDirectory;
    private final Set<Path> writtenFiles = new LinkedHashSet<>();

    private KonfigGenerator(Path outputDirectory) {
        this.outputDirectory = outputDirectory;
    }

    public static List<Path> generate(List<Path> specOutputs, List<Path> classpath, Path outputDirectory)
            throws IOException, ReflectiveOperationException {
        KonfigGenerator generator = new KonfigGenerator(outputDirectory.toAbsolutePath().normalize());
        generator.processSpecs(specOutputs, classpath);
        generator.removeStaleFiles();
        return List.copyOf(generator.writtenFiles);
    }

    private void processSpecs(List<Path> specOutputs, List<Path> classpath)
            throws IOException, ReflectiveOperationException {
        List<Path> classpathEntries = new ArrayList<>(specOutputs);
        classpathEntries.addAll(classpath);
        URL[] urls = new URL[classpathEntries.size()];
        for (int i = 0; i < classpathEntries.size(); i++) {
            urls[i] = toUrl(classpathEntries.get(i));
        }
        try (URLClassLoader specLoader = new URLClassLoader(urls, getClass().getClassLoader())) {
            List<String> classNames = new ArrayList<>();
            for (Path specOutput : specOutputs) {
                classNames.addAll(specClassNames(specOutput));
            }
            Set<String> generatedNames = new LinkedHashSet<>();
            for (String className : classNames) {
                Class<?> specClass = Class.forName(className, false, specLoader);
                if (!KonfigSpecs.isSpecClass(specClass)) {
                    continue;
                }
                List<KonfigSpecs.Entry> specEntries = KonfigSpecs.inspect(specClass);
                List<String> accessorMethods = new ArrayList<>();
                boolean usesInstance = specEntries.stream()
                        .anyMatch(entry -> !java.lang.reflect.Modifier.isStatic(entry.method().getModifiers()));
                validateGeneratedAccess(specClass, specEntries, usesInstance);
                for (KonfigSpecs.Entry entry : specEntries) {
                    if (entry.data().templatePaths().isEmpty()) {
                        throw new IllegalArgumentException(
                                "Spec method " + specClass.getName() + "#" + entry.method().getName()
                                        + " must declare at least one template with KonfigLoader.Builder.template(...)");
                    }
                    TemplateSchema schema = entry.data().loadTemplateSchema(specLoader);
                    String targetTypeName;
                    if (entry.declaredType() != null) {
                        TemplateCompatibilityChecker.verify(entry.declaredType(), schema, entry.data().engine());
                        targetTypeName = canonicalName(entry.declaredType());
                    } else {
                        targetTypeName = checkPackageName(entry.targetClassName());
                        if (!generatedNames.add(targetTypeName)) {
                            throw new IllegalArgumentException(
                                    "Duplicate generated configuration type: " + targetTypeName);
                        }
                        writeRecord(targetTypeName, schema);
                    }
                    boolean mapReturnType = isMapReturnType(entry.method());
                    String accessorTypeName = mapReturnType
                            ? "java.util.Map<java.lang.String, java.lang.Object>"
                            : targetTypeName;
                    String accessorClassName = mapReturnType ? "java.util.Map" : targetTypeName;
                    accessorMethods.add(accessorMethod(
                            specClass,
                            entry.method(),
                            accessorTypeName,
                            accessorClassName,
                            entry.declaredType() != null));
                }
                if (!accessorMethods.isEmpty()) {
                    String accessorName = checkPackageName(accessorName(specClass));
                    if (!generatedNames.add(accessorName)) {
                        throw new IllegalArgumentException("Duplicate generated configuration type: " + accessorName);
                    }
                    writeAccessor(accessorName, specClass, usesInstance, accessorMethods);
                }
            }
        }
    }

    private static List<String> specClassNames(Path specOutput) throws IOException {
        if (!Files.isDirectory(specOutput)) {
            return List.of();
        }
        try (var paths = Files.walk(specOutput)) {
            return paths.filter(Files::isRegularFile)
                    .map(specOutput::relativize)
                    .map(Path::toString)
                    .filter(name -> name.endsWith(".class"))
                    .map(name -> name.substring(0, name.length() - ".class".length())
                            .replace(specOutput.getFileSystem().getSeparator(), "."))
                    .filter(name -> !name.endsWith("module-info") && !name.endsWith("package-info"))
                    .sorted()
                    .toList();
        }
    }

    private static String accessorName(Class<?> specClass) {
        String specPackage = specClass.getPackageName();
        String binaryName = specPackage.isEmpty()
                ? specClass.getName()
                : specClass.getName().substring(specPackage.length() + 1);
        String packageName = KonfigSpecs.basePackage(specClass);
        String simpleName = binaryName.replace("$", "");
        return packageName + "." + simpleName;
    }

    private static void validateGeneratedAccess(
            Class<?> specClass, List<KonfigSpecs.Entry> entries, boolean usesInstance)
            throws ReflectiveOperationException {
        for (KonfigSpecs.Entry entry : entries) {
            if (!java.lang.reflect.Modifier.isPublic(entry.method().getModifiers())) {
                throw new IllegalArgumentException("Spec method " + specClass.getName() + "#"
                        + entry.method().getName() + " must be public for its generated accessor");
            }
        }
        if (!usesInstance) {
            return;
        }
        var constructor = specClass.getDeclaredConstructor();
        if (!java.lang.reflect.Modifier.isPublic(constructor.getModifiers())) {
            throw new IllegalArgumentException(
                    "Spec class " + specClass.getName() + " must have a public no-argument constructor");
        }
    }

    private String accessorMethod(
            Class<?> specClass,
            java.lang.reflect.Method method,
            String targetTypeName,
            String targetClassName,
            boolean checkCompatibility) {
        String methodName = method.getName();
        if (OBJECT_METHOD_NAMES.contains(methodName)) {
            throw new IllegalArgumentException("Spec method " + specClass.getName() + "#" + methodName
                    + " conflicts with a java.lang.Object method in the generated accessor");
        }
        String specReference = java.lang.reflect.Modifier.isStatic(method.getModifiers())
                ? canonicalName(specClass)
                : "SPEC";
        Set<String> exceptionTypes = new LinkedHashSet<>(
                List.of("java.io.IOException", "java.lang.ReflectiveOperationException"));
        for (Class<?> exceptionType : method.getExceptionTypes()) {
            exceptionTypes.add(canonicalName(exceptionType));
        }
        boolean mapReturnType = java.util.Map.class.getName().equals(targetClassName);
        return (mapReturnType ? "    @SuppressWarnings(\"unchecked\")\n" : "")
                + "    public static io.github.magicsleeve.konfig.KonfigLoader<" + targetTypeName + "> "
                + methodName + "()\n"
                + "            throws " + String.join(", ", exceptionTypes) + " {\n"
                + (mapReturnType ? "        return (io.github.magicsleeve.konfig.KonfigLoader<" + targetTypeName
                        + ">) (io.github.magicsleeve.konfig.KonfigLoader<?>) " : "        return ")
                + "io.github.magicsleeve.konfig.Konfig.getLoader(" + canonicalName(specClass) + ".class, \""
                + methodName + "\", " + targetClassName + ".class, " + specReference + "." + methodName + "(), "
                + checkCompatibility + ");\n"
                + "    }\n";
    }

    private static boolean isMapReturnType(java.lang.reflect.Method method) {
        java.lang.reflect.Type returnType = method.getGenericReturnType();
        if (!(returnType instanceof java.lang.reflect.ParameterizedType loaderType)
                || loaderType.getActualTypeArguments().length != 1) {
            return false;
        }
        java.lang.reflect.Type valueType = loaderType.getActualTypeArguments()[0];
        if (valueType instanceof java.lang.reflect.ParameterizedType parameterizedType) {
            return parameterizedType.getRawType() instanceof Class<?> rawType
                    && java.util.Map.class.isAssignableFrom(rawType);
        }
        return valueType instanceof Class<?> type && java.util.Map.class.isAssignableFrom(type);
    }

    private void writeAccessor(
            String qualifiedName, Class<?> specClass, boolean usesInstance, List<String> methods) throws IOException {
        int separator = qualifiedName.lastIndexOf('.');
        String packageName = separator < 0 ? "" : qualifiedName.substring(0, separator);
        String simpleName = separator < 0 ? qualifiedName : qualifiedName.substring(separator + 1);
        StringBuilder source = new StringBuilder();
        if (!packageName.isEmpty()) {
            source.append("package ").append(packageName).append(";\n\n");
        }
        source.append("public final class ").append(simpleName).append(" {\n\n");
        if (usesInstance) {
            String specType = canonicalName(specClass);
            source.append("    private static final ").append(specType).append(" SPEC = new ").append(specType)
                    .append("();\n\n");
        }
        source.append("    private ").append(simpleName).append("() {\n    }\n");
        for (String method : methods) {
            source.append("\n").append(method);
        }
        source.append("}\n");
        writeSource(qualifiedName, source.toString());
    }

    private void writeSource(String qualifiedName, String source) throws IOException {
        Path file = outputDirectory.resolve(qualifiedName.replace('.', '/') + ".java");
        if (!writtenFiles.add(file)) {
            throw new IllegalArgumentException("Duplicate generated configuration type: " + qualifiedName);
        }
        if (Files.isRegularFile(file) && Files.readString(file).equals(source)) {
            return;
        }
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }

    private void removeStaleFiles() throws IOException {
        if (!Files.isDirectory(outputDirectory)) {
            return;
        }
        List<Path> paths;
        try (var walk = Files.walk(outputDirectory)) {
            paths = walk.sorted((left, right) -> right.getNameCount() - left.getNameCount()).toList();
        }
        for (Path path : paths) {
            if (Files.isRegularFile(path) && !writtenFiles.contains(path)) {
                Files.delete(path);
            } else if (Files.isDirectory(path) && !path.equals(outputDirectory)) {
                try (var children = Files.list(path)) {
                    if (children.findAny().isEmpty()) {
                        Files.delete(path);
                    }
                }
            }
        }
    }

    private String canonicalName(Class<?> type) {
        String canonicalName = type.getCanonicalName();
        if (canonicalName == null) {
            throw new IllegalArgumentException("Type " + type.getName() + " must have a canonical name");
        }
        return canonicalName;
    }

    private void writeRecord(String qualifiedName, TemplateSchema schema) throws IOException {
        int separator = qualifiedName.lastIndexOf('.');
        String packageName = separator < 0 ? "" : qualifiedName.substring(0, separator);
        String simpleName = separator < 0 ? qualifiedName : qualifiedName.substring(separator + 1);
        if (!isIdentifier(simpleName)) {
            throw new IllegalArgumentException("Generated type name is not a valid Java identifier: " + simpleName);
        }
        StringBuilder source = new StringBuilder();
        if (!packageName.isEmpty()) {
            source.append("package ").append(packageName).append(";\n\n");
        }
        Set<String> groupTypes = new LinkedHashSet<>();
        groupTypes.add(simpleName);
        StringBuilder nestedRecords = new StringBuilder();
        List<String> components = new ArrayList<>();
        for (String format : TemplateSchemaParser.groupFormats(schema)) {
            String groupName = TemplateSchemaParser.groupName(format);
            String groupType = uniqueTypeName(toTypeName(groupName), groupName, groupTypes);
            Set<String> nestedNames = new LinkedHashSet<>(List.of(simpleName, groupType));
            StringBuilder groupRecords = new StringBuilder();
            List<String> groupComponents = KonfigEngine.ENV.equals(format)
                    ? environmentComponents(schema)
                    : objectComponents(schema.formatRoots().get(format), "", format, false, nestedNames, groupRecords);
            nestedRecords.append("    public record ").append(groupType).append("(")
                    .append(String.join(", ", groupComponents)).append(") {\n")
                    .append(groupRecords.toString().indent(4).stripTrailing().isEmpty()
                            ? ""
                            : groupRecords.toString().indent(4))
                    .append("    }\n");
            components.add(groupType + " " + groupName);
        }
        source.append("public record ").append(simpleName).append("(").append(String.join(", ", components))
                .append(") {\n");
        source.append(nestedRecords);
        source.append("}\n");
        writeSource(qualifiedName, source.toString());
    }

    private List<String> environmentComponents(TemplateSchema schema) {
        List<String> components = new ArrayList<>();
        Set<String> fieldNames = new LinkedHashSet<>();
        schema.environmentVariables().forEach((name, scalar) -> {
            String fieldName = environmentFieldName(name);
            if (!fieldNames.add(fieldName)) {
                throw new IllegalArgumentException("Environment variables map to the same property name '" + fieldName
                        + "' at '" + name + "'");
            }
            components.add("@io.github.magicsleeve.konfig.Konfig.SystemEnv(name = " + literal(name) + ") "
                    + scalarTypeName(scalar, true) + " " + fieldName);
        });
        return components;
    }

    private List<String> objectComponents(
            TemplateObject object,
            String path,
            String format,
            boolean element,
            Set<String> nestedNames,
            StringBuilder nestedRecords) {
        List<String> components = new ArrayList<>();
        Set<String> fieldNames = new LinkedHashSet<>();
        for (var field : object.fields().entrySet()) {
            String key = field.getKey();
            String childPath = path.isEmpty() ? key : path + "." + key;
            String fieldName = toFieldName(key);
            if (!fieldNames.add(fieldName)) {
                throw new IllegalArgumentException("Template keys under '" + path + "' in " + format
                        + " templates map to the same property name '" + fieldName + "' at '" + childPath + "'");
            }
            TemplateNode node = field.getValue();
            String componentType = typeName(node, key, childPath, format, element, true, nestedNames, nestedRecords);
            String annotation = node instanceof TemplateObject
                    ? ""
                    : annotation(format) + "(name = " + literal(element ? key : childPath)
                            + (element ? "" : ", relative = false") + ") ";
            components.add(annotation + componentType + " " + fieldName);
        }
        return components;
    }

    private static String annotation(String format) {
        String name = switch (format) {
            case "YAML" -> "Yaml";
            case "JSON" -> "Json";
            case "TOML" -> "Toml";
            case "XML" -> "Xml";
            default -> "Properties";
        };
        return "@io.github.magicsleeve.konfig.Konfig." + name;
    }

    private static String literal(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private String typeName(
            TemplateNode node,
            String key,
            String path,
            String format,
            boolean element,
            boolean primitiveAllowed,
            Set<String> nestedNames,
            StringBuilder nestedRecords) {
        return switch (node) {
            case TemplateScalar scalar -> scalarTypeName(scalar, primitiveAllowed);
            case TemplateObject object -> {
                String nestedName = uniqueTypeName(toTypeName(key), key, nestedNames);
                appendNestedRecord(nestedName,
                        objectComponents(object, path, format, element, nestedNames, nestedRecords), nestedRecords);
                yield nestedName;
            }
            case TemplateCollection collection -> "java.util.List<"
                    + elementTypeName(collection.element(), key, "Item", path, format, nestedNames, nestedRecords) + ">";
            case TemplateMap map -> "java.util.Map<java.lang.String, "
                    + elementTypeName(map.value(), key, "Value", path, format, nestedNames, nestedRecords) + ">";
        };
    }

    private String elementTypeName(
            TemplateNode node,
            String key,
            String suffix,
            String path,
            String format,
            Set<String> nestedNames,
            StringBuilder nestedRecords) {
        if (node instanceof TemplateObject object) {
            String nestedName = uniqueTypeName(toTypeName(key) + suffix, key, nestedNames);
            appendNestedRecord(nestedName,
                    objectComponents(object, "", format, true, nestedNames, nestedRecords), nestedRecords);
            return nestedName;
        }
        if (node instanceof TemplateCollection && suffix.equals("Item")) {
            throw new IllegalArgumentException("Nested collections are not supported at '" + path + "'");
        }
        return typeName(node, key, path, format, true, false, nestedNames, nestedRecords);
    }

    private void appendNestedRecord(String typeName, List<String> components, StringBuilder nestedRecords) {
        nestedRecords.append("    public record ")
                .append(typeName)
                .append("(")
                .append(String.join(", ", components))
                .append(") {}\n");
    }

    private static String scalarTypeName(TemplateScalar scalar, boolean primitiveAllowed) {
        Class<?> type = scalar.javaType();
        if (type.isPrimitive()) {
            return primitiveAllowed ? type.getName() : KonfigEngine.boxed(type).getName();
        }
        return type.getName();
    }

    private String environmentFieldName(String name) {
        StringBuilder result = new StringBuilder();
        boolean capitalize = false;
        for (char character : name.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            if (character == '_') {
                capitalize = !result.isEmpty();
            } else if (capitalize) {
                result.append(Character.toUpperCase(character));
                capitalize = false;
            } else {
                result.append(character);
            }
        }
        return toFieldName(result.toString());
    }

    private String toFieldName(String value) {
        String typeName = toTypeName(value);
        String fieldName = Character.toLowerCase(typeName.charAt(0)) + typeName.substring(1);
        if (!isIdentifier(fieldName)) {
            fieldName += "Value";
        }
        return fieldName;
    }

    private String toTypeName(String value) {
        StringBuilder result = new StringBuilder();
        boolean capitalize = true;
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (!Character.isJavaIdentifierPart(character)) {
                capitalize = true;
            } else if (result.isEmpty()) {
                result.append(Character.isJavaIdentifierStart(character) ? Character.toUpperCase(character) : 'N')
                        .append(Character.isJavaIdentifierStart(character) ? "" : character);
                capitalize = false;
            } else if (capitalize) {
                result.append(Character.toUpperCase(character));
                capitalize = false;
            } else {
                result.append(character);
            }
        }
        if (result.isEmpty()) {
            return "Value";
        }
        String resultName = result.toString();
        return isIdentifier(resultName) ? resultName : resultName + "Type";
    }

    private String uniqueTypeName(String name, String path, Set<String> usedNames) {
        if (!usedNames.add(name)) {
            throw new IllegalArgumentException("Generated type name '" + name + "' for template key '" + path
                    + "' conflicts with another generated type; rename the template key or set className");
        }
        return name;
    }

    private boolean isIdentifier(String value) {
        return SourceVersion.isIdentifier(value) && !SourceVersion.isKeyword(value);
    }

    private String checkPackageName(String qualifiedName) {
        int separator = qualifiedName.lastIndexOf('.');
        if (separator < 0) {
            return qualifiedName;
        }
        for (String segment : qualifiedName.substring(0, separator).split("\\.", -1)) {
            if (!isIdentifier(segment)) {
                throw new IllegalArgumentException("Generated package name is not valid: " + qualifiedName);
            }
        }
        return qualifiedName;
    }

    private URL toUrl(Path path) throws MalformedURLException {
        return path.toAbsolutePath().normalize().toUri().toURL();
    }
}
