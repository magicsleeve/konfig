package io.github.emuggie.konfig;

import io.github.emuggie.konfig.configuration.JsonConfiguration;
import io.github.emuggie.konfig.configuration.PropertiesConfiguration;
import io.github.emuggie.konfig.configuration.SystemEnvConfiguration;
import io.github.emuggie.konfig.configuration.XmlConfiguration;
import io.github.emuggie.konfig.configuration.YamlConfiguration;
import io.github.emuggie.konfig.configuration.TomlConfiguration;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import io.github.emuggie.konfig.converter.SystemEnvNameConverter;
import io.github.emuggie.konfig.schema.TemplateSchema;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

public final class Konfig {

    private Konfig() {
    }

    private static final KonfigRegistry REGISTRY = new KonfigRegistry();

    public static void register(Class<?>... specClasses) throws IOException, ReflectiveOperationException {
        for (Class<?> specClass : Objects.requireNonNull(specClasses, "specClasses")) {
            REGISTRY.register(specClass);
        }
    }

    public static <T> ValueObject<T> valueObject(Class<?> specClass, String methodName, Class<T> targetType)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(targetType, "targetType");
        KonfigRegistry.Registration registration = REGISTRY.find(specClass, methodName);
        if (!registration.targetClass().equals(targetType)) {
            throw new IllegalArgumentException(specClass.getName() + "#" + methodName + " targets "
                    + registration.targetClass().getName() + ", not " + targetType.getName());
        }
        @SuppressWarnings("unchecked")
        ValueObject<T> valueObject = (ValueObject<T>) registration.valueObject();
        return valueObject;
    }

    public static <T> ValueObject<T> valueObject(
            Class<?> specClass,
            String methodName,
            Class<T> targetType,
            ValueObject<?> configuredValueObject,
            boolean checkCompatibility)
            throws IOException, ReflectiveOperationException {
        Objects.requireNonNull(targetType, "targetType");
        KonfigRegistry.Registration registration = REGISTRY.registerGenerated(
                specClass, methodName, targetType, configuredValueObject, checkCompatibility);
        @SuppressWarnings("unchecked")
        ValueObject<T> valueObject = (ValueObject<T>) registration.valueObject();
        return valueObject;
    }

    static void clearRegistry() {
        REGISTRY.clear();
    }

    static ClassLoader defaultClassLoader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader == null ? Konfig.class.getClassLoader() : loader;
    }

    private enum ConfigurationFormat {
        YAML,
        JSON,
        XML,
        PROPERTIES,
        ENV,
        TOML
    }

    public static final class ValueObject<T> {

        private final Class<T> targetType;
        private final List<String> templatePaths;
        private final String className;
        private final String modelClassName;
        private final List<SourceStep> sources;
        private final SystemEnvConfiguration systemEnv;
        private final PropertiesConfiguration properties;
        private final YamlConfiguration yamlConfiguration;
        private final XmlConfiguration xmlConfiguration;
        private final JsonConfiguration jsonConfiguration;
        private final TomlConfiguration tomlConfiguration;
        private final Validator validator;
        private final boolean verified;

        private ValueObject(Builder<T> builder) {
            this.targetType = builder.targetType;
            this.templatePaths = List.copyOf(builder.templatePaths);
            this.className = builder.className;
            this.modelClassName = null;
            this.sources = List.copyOf(builder.sources);
            this.systemEnv = builder.systemEnv;
            this.properties = builder.properties;
            this.yamlConfiguration = builder.yamlConfiguration;
            this.xmlConfiguration = builder.xmlConfiguration;
            this.jsonConfiguration = builder.jsonConfiguration;
            this.tomlConfiguration = builder.tomlConfiguration;
            this.validator = builder.validator;
            this.verified = false;
        }

        private ValueObject(
                ValueObject<?> original, Class<T> targetType, List<SourceStep> sources, boolean verified) {
            this(original, targetType, sources, verified, original.modelClassName);
        }

        private ValueObject(
                ValueObject<?> original,
                Class<T> targetType,
                List<SourceStep> sources,
                boolean verified,
                String modelClassName) {
            this.targetType = targetType;
            this.templatePaths = original.templatePaths;
            this.className = original.className;
            this.modelClassName = modelClassName;
            this.sources = List.copyOf(sources);
            this.systemEnv = original.systemEnv;
            this.properties = original.properties;
            this.yamlConfiguration = original.yamlConfiguration;
            this.xmlConfiguration = original.xmlConfiguration;
            this.jsonConfiguration = original.jsonConfiguration;
            this.tomlConfiguration = original.tomlConfiguration;
            this.validator = original.validator;
            this.verified = verified;
        }

        public static <T> Builder<T> builder() {
            return new Builder<>();
        }

        public static <T> Builder<T> builder(Class<T> targetType) {
            return new Builder<>(Objects.requireNonNull(targetType, "targetType"));
        }

        public Optional<Class<T>> targetType() {
            return Optional.ofNullable(targetType);
        }

        ValueObject<?> verifiedFor(Class<?> targetType, String modelClassName) {
            return new ValueObject<>(this, Objects.requireNonNull(targetType, "targetType"), sources, true,
                    modelClassName);
        }

        private ValueObject<T> copyWithSources(List<SourceStep> updatedSources) {
            return new ValueObject<>(this, targetType, updatedSources, verified);
        }

        private static String normalizeResourcePath(String resourcePath) {
            String normalized = Objects.requireNonNull(resourcePath, "resourcePath").replace('\\', '/');
            while (normalized.startsWith("/")) {
                normalized = normalized.substring(1);
            }
            if (normalized.isBlank()) {
                throw new IllegalArgumentException("resourcePath must not be blank");
            }
            return normalized;
        }

        private static InputStream openResource(Class<?> targetType, String resourcePath) throws IOException {
            ClassLoader loader = targetType.getClassLoader();
            InputStream input = loader == null
                    ? ClassLoader.getSystemResourceAsStream(resourcePath)
                    : loader.getResourceAsStream(resourcePath);
            if (input == null) {
                throw new FileNotFoundException("Classpath resource not found: " + resourcePath);
            }
            return input;
        }

        public ValueObject<T> file(String filePath) {
            return file(Path.of(Objects.requireNonNull(filePath, "filePath")));
        }

        public ValueObject<T> file(Path filePath) {
            Builder<T> copy = new Builder<>(this);
            copy.file(filePath);
            return copyWithSources(copy.sources);
        }

        public ValueObject<T> resource(String resourcePath) {
            Builder<T> copy = new Builder<>(this);
            copy.resource(resourcePath);
            return copyWithSources(copy.sources);
        }

        public ValueObject<T> env() {
            Builder<T> copy = new Builder<>(this);
            copy.env.all();
            return copyWithSources(copy.sources);
        }

        public T build() throws IOException, ReflectiveOperationException {
            if (targetType == null) {
                throw new IllegalStateException("Target class is not resolved for this ValueObject");
            }
            if (Map.class.isAssignableFrom(targetType) && modelClassName != null) {
                return load();
            }
            return verified ? loadWithoutCompatibilityCheck(targetType) : load(targetType);
        }

        public List<String> templatePaths() {
            return templatePaths;
        }

        public Optional<String> className() {
            return Optional.ofNullable(className);
        }

        public SystemEnvConfiguration systemEnvConfiguration() {
            return systemEnv;
        }

        public PropertiesConfiguration propertiesConfiguration() {
            return properties;
        }

        public YamlConfiguration yamlConfiguration() {
            return yamlConfiguration;
        }

        public XmlConfiguration xmlConfiguration() {
            return xmlConfiguration;
        }

        public JsonConfiguration jsonConfiguration() {
            return jsonConfiguration;
        }

        public TomlConfiguration tomlConfiguration() {
            return tomlConfiguration;
        }

        public TemplateSchema loadTemplateSchema() throws IOException {
            return loadTemplateSchema(targetType == null ? defaultClassLoader() : targetType.getClassLoader());
        }

        public TemplateSchema loadTemplateSchema(ClassLoader loader) throws IOException {
            return TemplateSchemaParser.parse(this, loader);
        }

        public void checkCompatibility(Class<?> clazz) throws IOException {
            Objects.requireNonNull(clazz, "clazz");
            TemplateCompatibilityChecker.verify(clazz, loadTemplateSchema(clazz.getClassLoader()), engine());
        }

        KonfigEngine engine() {
            return new KonfigEngine(
                    systemEnv, properties, yamlConfiguration, xmlConfiguration, jsonConfiguration, tomlConfiguration);
        }

        @SuppressWarnings("unchecked")
        T load() throws IOException, ReflectiveOperationException {
            if (targetType != null && Map.class.isAssignableFrom(targetType) && modelClassName != null) {
                Class<?> modelType = Class.forName(modelClassName, true, defaultClassLoader());
                return (T) toMap(loadWithoutCompatibilityCheck(modelType));
            }
            if (targetType != null && targetType != Object.class && !Map.class.isAssignableFrom(targetType)) {
                return load(targetType);
            }
            if (modelClassName != null) {
                Class<?> resolved = Class.forName(modelClassName);
                return (T) loadWithoutCompatibilityCheck(resolved);
            }
            throw new IllegalStateException("Target type is not specified; call load(Class) or resolve via KonfigSpecs");
        }

        private static Object toMap(Object value) throws ReflectiveOperationException {
            if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
                return value;
            }
            if (value instanceof Map<?, ?> mapping) {
                Map<String, Object> result = new java.util.LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : mapping.entrySet()) {
                    result.put(String.valueOf(entry.getKey()), toMap(entry.getValue()));
                }
                return result;
            }
            if (value instanceof List<?> items) {
                List<Object> result = new ArrayList<>(items.size());
                for (Object item : items) {
                    result.add(toMap(item));
                }
                return result;
            }
            if (value.getClass().isRecord()) {
                Map<String, Object> result = new java.util.LinkedHashMap<>();
                for (var component : value.getClass().getRecordComponents()) {
                    result.put(component.getName(), toMap(component.getAccessor().invoke(value)));
                }
                return result;
            }
            return value;
        }

        <R> R load(Class<R> clazz) throws IOException, ReflectiveOperationException {
            Objects.requireNonNull(clazz, "clazz");
            if (!templatePaths.isEmpty()) {
                checkCompatibility(clazz);
            }
            return loadWithoutCompatibilityCheck(clazz);
        }

        <R> R loadWithoutCompatibilityCheck(Class<R> clazz) throws IOException, ReflectiveOperationException {
            Objects.requireNonNull(clazz, "clazz");
            KonfigEngine konfig = engine();
            TemplateSchema schema = templatePaths.isEmpty()
                    ? TemplateSchema.EMPTY
                    : loadTemplateSchema(clazz.getClassLoader());
            BuildValues values = new BuildValues();
            for (SourceStep step : sources) {
                if (step.clearsEnvironment()) {
                    values.clearEnvironment();
                    continue;
                }
                values.setEnvironmentSource(step.environment());
                step.source().loadInto(konfig, clazz, values, schema, step.format());
                values.setEnvironmentSource(false);
            }
            R configuration = konfig.instantiate(clazz, List.of(), values);
            Validator activeValidator = validator == null ? DefaultValidation.VALIDATOR : validator;
            if (activeValidator.getConstraintsForClass(clazz).isBeanConstrained()) {
                var violations = activeValidator.validate(configuration);
                if (!violations.isEmpty()) {
                    throw new ConstraintViolationException(violations);
                }
            }
            return configuration;
        }

        public static final class Builder<T> {

            private final Class<T> targetType;
            private final List<SourceStep> sources = new ArrayList<>();
            private final List<String> templatePaths = new ArrayList<>();
            private String className;
            private SystemEnvConfiguration systemEnv = SystemEnvConfiguration.DEFAULT;
            private PropertiesConfiguration properties = PropertiesConfiguration.DEFAULT;
            private YamlConfiguration yamlConfiguration = YamlConfiguration.DEFAULT;
            private XmlConfiguration xmlConfiguration = XmlConfiguration.DEFAULT;
            private JsonConfiguration jsonConfiguration = JsonConfiguration.DEFAULT;
            private TomlConfiguration tomlConfiguration = TomlConfiguration.DEFAULT;
            private Validator validator;

            public final PropertySources property = new PropertySources();
            public final EnvironmentSources env = new EnvironmentSources();
            public final XmlSources xml = new XmlSources();
            public final YamlSources yaml = new YamlSources();
            public final JsonSources json = new JsonSources();
            public final TomlSources toml = new TomlSources();

            private Builder(Class<T> targetType) {
                this.targetType = targetType;
                if (targetType != null && !Map.class.isAssignableFrom(targetType)) {
                    this.className = targetType.getSimpleName();
                }
            }

            private Builder() {
                this.targetType = null;
            }

            private Builder(ValueObject<T> valueObject) {
                this.targetType = valueObject.targetType;
                this.sources.addAll(valueObject.sources);
                this.templatePaths.addAll(valueObject.templatePaths);
                this.className = valueObject.className;
                this.systemEnv = valueObject.systemEnv;
                this.properties = valueObject.properties;
                this.yamlConfiguration = valueObject.yamlConfiguration;
                this.xmlConfiguration = valueObject.xmlConfiguration;
                this.jsonConfiguration = valueObject.jsonConfiguration;
                this.tomlConfiguration = valueObject.tomlConfiguration;
                this.validator = valueObject.validator;
            }

            public Builder<T> template(String templatePath) {
                this.templatePaths.add(normalizeResourcePath(templatePath));
                return this;
            }

            public Builder<T> templates(String... templatePaths) {
                Objects.requireNonNull(templatePaths, "templatePaths");
                for (String templatePath : templatePaths) {
                    template(templatePath);
                }
                return this;
            }

            public Builder<T> templates(List<String> templatePaths) {
                Objects.requireNonNull(templatePaths, "templatePaths");
                for (String templatePath : templatePaths) {
                    template(templatePath);
                }
                return this;
            }

            public Builder<T> className(String className) {
                String trimmed = Objects.requireNonNull(className, "className").trim();
                if (trimmed.isEmpty()) {
                    throw new IllegalArgumentException("className must not be blank");
                }
                this.className = trimmed;
                return this;
            }

            public Builder<T> configure(Consumer<Builder<T>> customizer) {
                Objects.requireNonNull(customizer, "customizer").accept(this);
                return this;
            }

            public Builder<T> file(String filePath) {
                return file(Path.of(Objects.requireNonNull(filePath, "filePath")));
            }

            public Builder<T> file(Path filePath) {
                Path path = Objects.requireNonNull(filePath, "filePath");
                Path fileNamePath = path.getFileName();
                if (fileNamePath == null) {
                    throw new IllegalArgumentException("filePath must identify a file");
                }
                String fileName = fileNamePath.toString().toLowerCase(Locale.ROOT);
                if (fileName.endsWith(".yaml") || fileName.endsWith(".yml")) {
                    yaml.file(path);
                    return this;
                }
                if (fileName.endsWith(".json")) {
                    json.file(path);
                    return this;
                }
                if (fileName.endsWith(".toml")) {
                    toml.file(path);
                    return this;
                }
                if (fileName.endsWith(".xml")) {
                    xml.file(path);
                    return this;
                }
                if (fileName.endsWith(".properties")) {
                    property.file(path);
                    return this;
                }
                throw new IllegalArgumentException("Unsupported configuration file format: " + path);
            }

            public Builder<T> resource(String resourcePath) {
                String normalizedPath = normalizeResourcePath(resourcePath);
                String fileName = normalizedPath.substring(normalizedPath.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (fileName.endsWith(".yaml") || fileName.endsWith(".yml")) {
                    addStructuredSource(resourceLoader(normalizedPath, StructuredConfigurationLoader::loadYaml),
                            KonfigEngine::toYamlPropertyName, ConfigurationFormat.YAML);
                    return this;
                }
                if (fileName.endsWith(".json")) {
                    addStructuredSource(resourceLoader(normalizedPath, StructuredConfigurationLoader::loadJson),
                            KonfigEngine::toJsonPropertyName, ConfigurationFormat.JSON);
                    return this;
                }
                if (fileName.endsWith(".toml")) {
                    addStructuredSource(resourceLoader(normalizedPath, StructuredConfigurationLoader::loadToml),
                            KonfigEngine::toTomlPropertyName, ConfigurationFormat.TOML);
                    return this;
                }
                if (fileName.endsWith(".xml")) {
                    addStructuredSource(resourceLoader(normalizedPath, StructuredConfigurationLoader::loadXml),
                            KonfigEngine::toXmlPropertyName, ConfigurationFormat.XML);
                    return this;
                }
                if (fileName.endsWith(".properties")) {
                    addPropertiesSource(clazz -> {
                        java.util.Properties loaded = new java.util.Properties();
                        try (InputStream input = openResource(clazz, normalizedPath)) {
                            loaded.load(input);
                        }
                        return loaded;
                    });
                    return this;
                }
                throw new IllegalArgumentException("Unsupported configuration resource format: " + resourcePath);
            }

            public Builder<T> env() {
                env.all();
                return this;
            }

            public Builder<T> systemEnv(SystemEnvConfiguration systemEnv) {
                this.systemEnv = Objects.requireNonNull(systemEnv, "systemEnv");
                return this;
            }

            public Builder<T> properties(PropertiesConfiguration properties) {
                this.properties = Objects.requireNonNull(properties, "properties");
                return this;
            }

            public Builder<T> yaml(YamlConfiguration yaml) {
                this.yamlConfiguration = Objects.requireNonNull(yaml, "yaml");
                return this;
            }

            public Builder<T> xml(XmlConfiguration xml) {
                this.xmlConfiguration = Objects.requireNonNull(xml, "xml");
                return this;
            }

            public Builder<T> json(JsonConfiguration json) {
                this.jsonConfiguration = Objects.requireNonNull(json, "json");
                return this;
            }

            public Builder<T> toml(TomlConfiguration toml) {
                this.tomlConfiguration = Objects.requireNonNull(toml, "toml");
                return this;
            }

            public Builder<T> validator(Validator validator) {
                this.validator = Objects.requireNonNull(validator, "validator");
                return this;
            }

            public ValueObject<T> build() {
                return new ValueObject<>(this);
            }

            private void addSource(Source source, ConfigurationFormat format) {
                sources.add(new SourceStep(source, false, false, format));
            }

            private void addEnvironmentSource(String prefix) {
                sources.add(new SourceStep(
                        (konfig, clazz, values, schema, format) ->
                                loadEnvironment(konfig, clazz, values, prefix, schema, format),
                        true,
                        false,
                        ConfigurationFormat.ENV));
            }

            private void addStructuredSource(
                    StructuredLoader loader, KeyMapper keyMapper, ConfigurationFormat format) {
                addSource((konfig, clazz, values, schema, sourceFormat) -> {
                    Map<String, Object> loaded = loader.load(clazz);
                    Map<String, List<Field>> propertyPaths = konfig.getPropertyPaths(clazz);
                    Map<String, List<List<Field>>> annotatedPaths =
                            konfig.getAnnotatedPaths(clazz).getOrDefault(sourceFormat.name(), Map.of());
                    loaded.forEach((key, value) -> {
                        String propertyName = keyMapper.apply(konfig, key);
                        TemplateValueValidator.validate(schema, propertyName, value, sourceFormat.name());
                        List<Field> fieldPath = propertyPaths.get(propertyName);
                        if (fieldPath != null) {
                            values.put(fieldPath, value);
                        }
                        annotatedPaths.getOrDefault(key, List.of()).forEach(path -> values.put(path, value));
                    });
                }, format);
            }

            private void addPropertiesSource(PropertiesLoader loader) {
                addSource((konfig, clazz, values, schema, sourceFormat) -> {
                    java.util.Properties loaded = loader.load(clazz);
                    Map<String, List<Field>> propertyPaths = konfig.getPropertyPaths(clazz);
                    Map<String, List<List<Field>>> annotatedPaths =
                            konfig.getAnnotatedPaths(clazz).getOrDefault(sourceFormat.name(), Map.of());
                    loaded.stringPropertyNames().forEach(name -> {
                        String propertyName = konfig.toPropertyName(name);
                        String value = loaded.getProperty(name);
                        TemplateValueValidator.validate(schema, propertyName, value, sourceFormat.name());
                        konfig.putPropertyValue(propertyPaths, values, propertyName, value);
                        String rawKey = konfig.toRawPropertiesKey(name);
                        annotatedPaths.forEach((key, paths) -> {
                            if (rawKey.equals(key) || rawKey.startsWith(key + ".")) {
                                paths.forEach(path ->
                                        konfig.putPropertyValue(Map.of(key, path), values, rawKey, value));
                            }
                        });
                    });
                }, ConfigurationFormat.PROPERTIES);
            }

            private static StructuredLoader resourceLoader(String resourcePath, ResourceLoader loader) {
                return clazz -> {
                    try (InputStream input = openResource(clazz, resourcePath)) {
                        return loader.load(input);
                    }
                };
            }

            private void loadEnvironment(
                    KonfigEngine konfig,
                    Class<?> clazz,
                    Map<List<Field>, Object> values,
                    String prefix,
                    TemplateSchema schema,
                    ConfigurationFormat sourceFormat) {
                Map<String, List<Field>> environmentPaths = konfig.getSystemEnvNames(clazz, prefix);
                Map<String, List<Field>> propertyPaths = konfig.getPropertyPaths(clazz);
                Map<String, String> environment = System.getenv();
                konfig.getAnnotatedPaths(clazz).getOrDefault(FieldKey.ENV, Map.of()).forEach((name, paths) -> {
                    String value = environment.get(name);
                    if (value != null) {
                        TemplateValueValidator.validateEnvironment(schema, name, value);
                        paths.forEach(path -> values.put(path, value));
                    }
                });
                environmentPaths.forEach((name, path) -> {
                    String value = environment.get(name);
                    if (value != null) {
                        String propertyName = propertyPaths.entrySet().stream()
                                .filter(entry -> entry.getValue().equals(path))
                                .map(Map.Entry::getKey)
                                .findFirst()
                                .orElse(null);
                        if (propertyName != null) {
                            TemplateValueValidator.validate(schema, propertyName, value, sourceFormat.name());
                        }
                        values.put(path, value);
                    }
                });
                Map<String, String> indexedEnvironmentPaths =
                        konfig.getIndexedSystemEnvPropertyNames(clazz, prefix, environment.keySet());
                indexedEnvironmentPaths.forEach((name, propertyName) -> {
                    String value = environment.get(name);
                    if (value != null) {
                        TemplateValueValidator.validate(schema, propertyName, value, sourceFormat.name());
                        konfig.putPropertyValue(propertyPaths, values, propertyName, value);
                    }
                });
                environment.forEach((name, value) -> {
                    if (environmentPaths.containsKey(name) || indexedEnvironmentPaths.containsKey(name)) {
                        return;
                    }
                    String propertyName = konfig.toIndexedSystemEnvPropertyName(name, prefix);
                    if (propertyName != null) {
                        konfig.putPropertyValue(propertyPaths, values, propertyName, value);
                    }
                });
            }

            public final class PropertySources {

                private PropertySources() {
                }

                public PropertySources file(String filePath) {
                    return file(Path.of(Objects.requireNonNull(filePath, "filePath")));
                }

                public PropertySources file(Path filePath) {
                    Path path = Objects.requireNonNull(filePath, "filePath");
                    addPropertiesSource(clazz -> {
                        java.util.Properties loaded = new java.util.Properties();
                        try (InputStream input = Files.newInputStream(path)) {
                            loaded.load(input);
                        }
                        return loaded;
                    });
                    return this;
                }

                public PropertySources delimiter(String delimiter) {
                    properties = new PropertiesConfiguration(delimiter, properties.converter());
                    return this;
                }

                public PropertySources converter(PropertyNameConverter converter) {
                    properties = new PropertiesConfiguration(properties.delimiter(), converter);
                    return this;
                }

                public PropertySources property(java.util.Properties sourceProperties) {
                    java.util.Properties copy = new java.util.Properties();
                    Objects.requireNonNull(sourceProperties, "properties").stringPropertyNames().forEach(name ->
                            copy.setProperty(name, sourceProperties.getProperty(name)));
                    addPropertiesSource(clazz -> copy);
                    return this;
                }
            }

            public final class EnvironmentSources {

                private EnvironmentSources() {
                }

                public EnvironmentSources all() {
                    addEnvironmentSource("");
                    return this;
                }

                public EnvironmentSources prefix(String prefix) {
                    String environmentPrefix = Objects.requireNonNull(prefix, "prefix");
                    addEnvironmentSource(environmentPrefix);
                    return this;
                }

                public EnvironmentSources none() {
                    sources.add(new SourceStep(null, false, true, null));
                    return this;
                }

                public EnvironmentSources delimiter(String delimiter) {
                    systemEnv = new SystemEnvConfiguration(delimiter, systemEnv.converter());
                    return this;
                }

                public EnvironmentSources converter(SystemEnvNameConverter converter) {
                    systemEnv = new SystemEnvConfiguration(systemEnv.delimiter(), converter);
                    return this;
                }
            }

            public final class XmlSources {

                private XmlSources() {
                }

                public XmlSources file(String filePath) {
                    return file(Path.of(Objects.requireNonNull(filePath, "filePath")));
                }

                public XmlSources file(Path filePath) {
                    Path path = Objects.requireNonNull(filePath, "filePath");
                    addStructuredSource(
                            clazz -> StructuredConfigurationLoader.loadXml(path),
                            KonfigEngine::toXmlPropertyName,
                            ConfigurationFormat.XML);
                    return this;
                }

                public XmlSources string(String source) {
                    String content = Objects.requireNonNull(source, "source");
                    addStructuredSource(
                            clazz -> StructuredConfigurationLoader.loadXml(content),
                            KonfigEngine::toXmlPropertyName,
                            ConfigurationFormat.XML);
                    return this;
                }

                public XmlSources converter(PropertyNameConverter converter) {
                    xmlConfiguration = new XmlConfiguration(converter);
                    return this;
                }
            }

            public final class YamlSources {

                private YamlSources() {
                }

                public YamlSources file(String filePath) {
                    return file(Path.of(Objects.requireNonNull(filePath, "filePath")));
                }

                public YamlSources file(Path filePath) {
                    Path path = Objects.requireNonNull(filePath, "filePath");
                    addStructuredSource(
                            clazz -> StructuredConfigurationLoader.loadYaml(path),
                            KonfigEngine::toYamlPropertyName,
                            ConfigurationFormat.YAML);
                    return this;
                }

                public YamlSources string(String source) {
                    String content = Objects.requireNonNull(source, "source");
                    addStructuredSource(
                            clazz -> StructuredConfigurationLoader.loadYaml(content),
                            KonfigEngine::toYamlPropertyName,
                            ConfigurationFormat.YAML);
                    return this;
                }

                public YamlSources converter(PropertyNameConverter converter) {
                    yamlConfiguration = new YamlConfiguration(converter);
                    return this;
                }
            }

            public final class JsonSources {

                private JsonSources() {
                }

                public JsonSources file(String filePath) {
                    return file(Path.of(Objects.requireNonNull(filePath, "filePath")));
                }

                public JsonSources file(Path filePath) {
                    Path path = Objects.requireNonNull(filePath, "filePath");
                    addStructuredSource(
                            clazz -> StructuredConfigurationLoader.loadJson(path),
                            KonfigEngine::toJsonPropertyName,
                            ConfigurationFormat.JSON);
                    return this;
                }

                public JsonSources string(String source) {
                    String content = Objects.requireNonNull(source, "source");
                    addStructuredSource(
                            clazz -> StructuredConfigurationLoader.loadJson(content),
                            KonfigEngine::toJsonPropertyName,
                            ConfigurationFormat.JSON);
                    return this;
                }

                public JsonSources converter(PropertyNameConverter converter) {
                    jsonConfiguration = new JsonConfiguration(converter);
                    return this;
                }
            }

            public final class TomlSources {
                public TomlSources file(String filePath) { return file(Path.of(Objects.requireNonNull(filePath, "filePath"))); }
                public TomlSources file(Path filePath) {
                    Path path = Objects.requireNonNull(filePath, "filePath");
                    addStructuredSource(clazz -> StructuredConfigurationLoader.loadToml(path), KonfigEngine::toTomlPropertyName, ConfigurationFormat.TOML);
                    return this;
                }
                public TomlSources string(String source) {
                    String content = Objects.requireNonNull(source, "source");
                    addStructuredSource(clazz -> StructuredConfigurationLoader.loadToml(content), KonfigEngine::toTomlPropertyName, ConfigurationFormat.TOML);
                    return this;
                }
                public TomlSources converter(PropertyNameConverter converter) {
                    tomlConfiguration = new TomlConfiguration(converter);
                    return this;
                }
            }
        }

        @FunctionalInterface
        private interface Source {
            void loadInto(
                    KonfigEngine konfig,
                    Class<?> clazz,
                    Map<List<Field>, Object> values,
                    TemplateSchema schema,
                    ConfigurationFormat format)
                    throws IOException;
        }

        @FunctionalInterface
        private interface StructuredLoader {
            Map<String, Object> load(Class<?> clazz) throws IOException;
        }

        @FunctionalInterface
        private interface PropertiesLoader {
            java.util.Properties load(Class<?> clazz) throws IOException;
        }

        @FunctionalInterface
        private interface ResourceLoader {
            Map<String, Object> load(InputStream input) throws IOException;
        }

        @FunctionalInterface
        private interface KeyMapper {
            String apply(KonfigEngine konfig, String key);
        }

        private record SourceStep(
                Source source, boolean environment, boolean clearsEnvironment, ConfigurationFormat format) {}

        private record PriorValue(boolean present, Object value) {}

        private static final class DefaultValidation {

            private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
            private static final Validator VALIDATOR = FACTORY.getValidator();
        }

        private static final class BuildValues extends HashMap<List<Field>, Object> {

            private final Map<List<Field>, PriorValue> environmentValues = new HashMap<>();
            private boolean environmentSource;

            void setEnvironmentSource(boolean environmentSource) {
                this.environmentSource = environmentSource;
            }

            void clearEnvironment() {
                environmentValues.forEach((path, priorValue) -> {
                    if (priorValue.present()) {
                        super.put(path, priorValue.value());
                    } else {
                        super.remove(path);
                    }
                });
                environmentValues.clear();
            }

            @Override
            public Object put(List<Field> path, Object value) {
                if (environmentSource) {
                    environmentValues.putIfAbsent(path, new PriorValue(containsKey(path), super.get(path)));
                } else {
                    environmentValues.remove(path);
                }
                return super.put(path, value);
            }
        }
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.METHOD})
    public @interface Configuration {
        String basePackage() default "";
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Json {
        String name();

        boolean relative() default true;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Yaml {
        String name();

        boolean relative() default true;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Toml {
        String name();

        boolean relative() default true;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Xml {
        String name();

        boolean relative() default true;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface Properties {
        String name();

        boolean relative() default true;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
    public @interface SystemEnv {
        String name();
    }
}
