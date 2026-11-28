package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.KeyOrigin;
import io.github.emuggie.konfig.schema.TemplateCollection;
import io.github.emuggie.konfig.schema.TemplateNode;
import io.github.emuggie.konfig.schema.TemplateObject;
import io.github.emuggie.konfig.schema.TemplateScalar;
import io.github.emuggie.konfig.schema.TemplateScalarType;
import io.github.emuggie.konfig.schema.TemplateSchema;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.annotation.processing.SupportedOptions;
import javax.annotation.processing.SupportedSourceVersion;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;

@SupportedAnnotationTypes("*")
@SupportedOptions({"konfig.specs.output", "konfig.specs.classpath"})
@SupportedSourceVersion(SourceVersion.RELEASE_21)
public final class KonfigProcessor extends AbstractProcessor {

    private static final Set<String> OBJECT_METHOD_NAMES =
            Set.of("getClass", "hashCode", "toString", "notify", "notifyAll", "wait", "clone", "finalize");

    private boolean processed;

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnvironment) {
        if (processed || roundEnvironment.processingOver()) {
            return false;
        }
        processed = true;
        String outputOption = processingEnv.getOptions().get("konfig.specs.output");
        String classpathOption = processingEnv.getOptions().get("konfig.specs.classpath");
        if (outputOption == null || classpathOption == null) {
            return false;
        }
        try {
            processSpecs(Path.of(outputOption), classpathOption);
            return true;
        } catch (IOException | ReflectiveOperationException | RuntimeException exception) {
            String message = exception.getMessage();
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Konfig generation failed: "
                            + (message == null || message.isBlank() ? exception.getClass().getName() : message));
            return true;
        }
    }

    private void processSpecs(Path specOutput, String classpath)
            throws IOException, ReflectiveOperationException {
        if (!Files.isDirectory(specOutput)) {
            return;
        }
        List<Path> classpathEntries = new ArrayList<>();
        classpathEntries.add(specOutput);
        for (String entry : classpath.split(Pattern.quote(File.pathSeparator))) {
            if (!entry.isBlank()) {
                classpathEntries.add(Path.of(entry));
            }
        }
        URL[] urls = new URL[classpathEntries.size()];
        for (int i = 0; i < classpathEntries.size(); i++) {
            urls[i] = toUrl(classpathEntries.get(i));
        }
        try (URLClassLoader specLoader = new URLClassLoader(urls, getClass().getClassLoader())) {
            List<String> classNames;
            try (var paths = Files.walk(specOutput)) {
                classNames = paths.filter(Files::isRegularFile)
                        .map(specOutput::relativize)
                        .map(Path::toString)
                        .filter(name -> name.endsWith(".class"))
                        .map(name -> name.substring(0, name.length() - ".class".length())
                                .replace(specOutput.getFileSystem().getSeparator(), "."))
                        .filter(name -> !name.endsWith("module-info") && !name.endsWith("package-info"))
                        .sorted()
                        .toList();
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
                                        + " must declare at least one template with ValueObject.Builder.template(...)");
                    }
                    TemplateSchema schema = entry.data().loadTemplateSchema(specLoader);
                    String targetTypeName;
                    if (entry.declaredType() != null) {
                        TemplateCompatibilityChecker.verify(entry.declaredType(), schema, entry.data().engine());
                        targetTypeName = canonicalName(entry.declaredType());
                    } else {
                        TemplateCompatibilityChecker.verifyNoDuplicateKeys(
                                schema, specClass.getName() + "#" + entry.method().getName());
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
                + "    public static io.github.emuggie.konfig.Konfig.ValueObject<" + targetTypeName + "> "
                + methodName + "()\n"
                + "            throws " + String.join(", ", exceptionTypes) + " {\n"
                + (mapReturnType ? "        return (io.github.emuggie.konfig.Konfig.ValueObject<" + targetTypeName
                        + ">) (io.github.emuggie.konfig.Konfig.ValueObject<?>) " : "        return ")
                + "io.github.emuggie.konfig.Konfig.valueObject(" + canonicalName(specClass) + ".class, \""
                + methodName + "\", " + targetClassName + ".class, " + specReference + "." + methodName + "(), "
                + checkCompatibility + ");\n"
                + "    }\n";
    }

    private static boolean isMapReturnType(java.lang.reflect.Method method) {
        java.lang.reflect.Type returnType = method.getGenericReturnType();
        if (!(returnType instanceof java.lang.reflect.ParameterizedType valueObjectType)
                || valueObjectType.getActualTypeArguments().length != 1) {
            return false;
        }
        java.lang.reflect.Type valueType = valueObjectType.getActualTypeArguments()[0];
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
        JavaFileObject file = processingEnv.getFiler().createSourceFile(qualifiedName);
        try (Writer writer = file.openWriter()) {
            writer.write(source.toString());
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
        Set<String> nestedNames = new LinkedHashSet<>();
        nestedNames.add(simpleName);
        StringBuilder nestedRecords = new StringBuilder();
        List<String> components = recordComponents(schema.root(), "", null, schema, nestedNames, nestedRecords);
        source.append("public record ").append(simpleName).append("(").append(String.join(", ", components))
                .append(") {\n");
        source.append(nestedRecords);
        source.append("}\n");
        JavaFileObject file = processingEnv.getFiler().createSourceFile(qualifiedName);
        try (Writer writer = file.openWriter()) {
            writer.write(source.toString());
        }
    }

    private List<String> recordComponents(
            TemplateObject object,
            String path,
            String elementFormat,
            TemplateSchema schema,
            Set<String> nestedNames,
            StringBuilder nestedRecords) {
        List<String> components = new ArrayList<>();
        for (var field : object.fields().entrySet()) {
            String key = field.getKey();
            String childPath = path.isEmpty() ? key : path + "." + key;
            TemplateNode node = field.getValue();
            String componentType = typeName(node, key, childPath, elementFormat, schema, nestedNames, nestedRecords);
            String annotation = node instanceof TemplateObject ? "" : keyAnnotation(key, childPath, elementFormat, schema);
            components.add(annotation + componentType + " " + toFieldName(key));
        }
        return components;
    }

    private String keyAnnotation(String key, String path, String elementFormat, TemplateSchema schema) {
        if (elementFormat != null) {
            return annotation(elementFormat) + "(name = " + literal(key) + ") ";
        }
        KeyOrigin origin = schema.origins().get(path);
        if (origin == null) {
            return "";
        }
        if (KonfigEngine.ENV.equals(origin.format())) {
            return "@io.github.emuggie.konfig.Konfig.SystemEnv(name = " + literal(origin.key()) + ") ";
        }
        return annotation(origin.format()) + "(name = " + literal(origin.key()) + ", relative = false) ";
    }

    private static String annotation(String format) {
        String name = switch (format) {
            case "YAML" -> "Yaml";
            case "JSON" -> "Json";
            case "TOML" -> "Toml";
            case "XML" -> "Xml";
            case "PROPERTIES" -> "Properties";
            default -> "SystemEnv";
        };
        return "@io.github.emuggie.konfig.Konfig." + name;
    }

    private static String literal(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private String typeName(
            TemplateNode node,
            String key,
            String path,
            String elementFormat,
            TemplateSchema schema,
            Set<String> nestedNames,
            StringBuilder nestedRecords) {
        if (node instanceof TemplateScalar scalar) {
            return scalarTypeName(scalar.type());
        }
        if (node instanceof TemplateObject object) {
            String nestedName = uniqueTypeName(toTypeName(key), key, nestedNames);
            appendNestedRecord(nestedName, object, path, elementFormat, schema, nestedNames, nestedRecords);
            return nestedName;
        }
        if (node instanceof TemplateCollection collection) {
            TemplateNode element = collection.element();
            String elementType;
            if (element instanceof TemplateObject object) {
                String nestedName = uniqueTypeName(toTypeName(key) + "Item", key, nestedNames);
                String format = elementFormat != null ? elementFormat : elementFormat(schema, path);
                appendNestedRecord(nestedName, object, path + "[]", format, schema, nestedNames, nestedRecords);
                elementType = nestedName;
            } else if (element instanceof TemplateCollection) {
                throw new IllegalArgumentException("Nested collections are not supported at '" + path + "'");
            } else {
                elementType = typeName(element, key, path, elementFormat, schema, nestedNames, nestedRecords);
            }
            return "java.util.List<" + elementType + ">";
        }
        throw new IllegalStateException("Unsupported template node at '" + path + "'");
    }

    private static String elementFormat(TemplateSchema schema, String path) {
        KeyOrigin origin = schema.origins().get(path);
        if (origin == null || KonfigEngine.ENV.equals(origin.format())) {
            return "YAML";
        }
        return origin.format();
    }

    private void appendNestedRecord(
            String typeName,
            TemplateObject object,
            String path,
            String elementFormat,
            TemplateSchema schema,
            Set<String> nestedNames,
            StringBuilder nestedRecords) {
        List<String> components = recordComponents(object, path, elementFormat, schema, nestedNames, nestedRecords);
        nestedRecords.append("    public record ")
                .append(typeName)
                .append("(")
                .append(String.join(", ", components))
                .append(") {}\n");
    }

    private String scalarTypeName(TemplateScalarType type) {
        return switch (type) {
            case STRING -> "java.lang.String";
            case BOOLEAN -> "java.lang.Boolean";
            case INT -> "java.lang.Integer";
            case LONG -> "java.lang.Long";
            case DOUBLE -> "java.lang.Double";
            case BIG_INTEGER -> "java.math.BigInteger";
            case BIG_DECIMAL -> "java.math.BigDecimal";
            case DATE_TIME -> "java.time.LocalDateTime";
            case DATE -> "java.time.LocalDate";
            case TIME -> "java.time.LocalTime";
            case INSTANT -> "java.time.Instant";
            case UNKNOWN -> "java.lang.String";
        };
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
