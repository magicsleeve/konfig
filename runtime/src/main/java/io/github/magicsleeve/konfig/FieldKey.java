package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.deserializer.InheritDeserializer;
import io.github.magicsleeve.konfig.deserializer.JsonDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.PropertiesDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.SystemEnvDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.TomlDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.XmlDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.YamlDefaultDeserializer;
import io.github.magicsleeve.konfig.locator.InheritLocator;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

record FieldKey(
        String format,
        String name,
        boolean relative,
        Class<?> locator,
        Class<?> deserializer) {

    static final String ENV = "ENV";

    private static final Set<Class<?>> DEFAULT_DESERIALIZERS = Set.of(
            JsonDefaultDeserializer.class,
            YamlDefaultDeserializer.class,
            TomlDefaultDeserializer.class,
            XmlDefaultDeserializer.class,
            PropertiesDefaultDeserializer.class,
            SystemEnvDefaultDeserializer.class);

    static FieldKey of(Field field) {
        List<FieldKey> keys = new ArrayList<>();
        Konfig.Json json = field.getAnnotation(Konfig.Json.class);
        if (json != null) {
            keys.add(new FieldKey("JSON", json.name(), json.relative(), json.locator(), json.deserializer()));
        }
        Konfig.Yaml yaml = field.getAnnotation(Konfig.Yaml.class);
        if (yaml != null) {
            keys.add(new FieldKey("YAML", yaml.name(), yaml.relative(), yaml.locator(), yaml.deserializer()));
        }
        Konfig.Toml toml = field.getAnnotation(Konfig.Toml.class);
        if (toml != null) {
            keys.add(new FieldKey("TOML", toml.name(), toml.relative(), toml.locator(), toml.deserializer()));
        }
        Konfig.Xml xml = field.getAnnotation(Konfig.Xml.class);
        if (xml != null) {
            keys.add(new FieldKey("XML", xml.name(), xml.relative(), xml.locator(), xml.deserializer()));
        }
        Konfig.Properties properties = field.getAnnotation(Konfig.Properties.class);
        if (properties != null) {
            keys.add(new FieldKey("PROPERTIES", properties.name(), properties.relative(), properties.locator(),
                    properties.deserializer()));
        }
        Konfig.SystemEnv systemEnv = field.getAnnotation(Konfig.SystemEnv.class);
        if (systemEnv != null) {
            keys.add(new FieldKey(ENV, systemEnv.name(), false, InheritLocator.class, systemEnv.deserializer()));
        }
        if (keys.size() > 1) {
            throw new IllegalArgumentException("Field " + field.getDeclaringClass().getName() + "." + field.getName()
                    + " declares more than one key annotation");
        }
        return keys.isEmpty() ? null : keys.getFirst();
    }

    static boolean isDefaultDeserializer(Class<?> type) {
        return DEFAULT_DESERIALIZERS.contains(type);
    }

    static boolean isCustomDeserializer(Class<?> type) {
        return type != InheritDeserializer.class && !isDefaultDeserializer(type);
    }

    static boolean isAnnotated(Field field) {
        return field.isAnnotationPresent(Konfig.Json.class)
                || field.isAnnotationPresent(Konfig.Yaml.class)
                || field.isAnnotationPresent(Konfig.Toml.class)
                || field.isAnnotationPresent(Konfig.Xml.class)
                || field.isAnnotationPresent(Konfig.Properties.class)
                || field.isAnnotationPresent(Konfig.SystemEnv.class);
    }

    static boolean hasCustomDeserializer(Field field) {
        FieldKey key = of(field);
        return key != null && key.customDeserializer();
    }

    boolean environment() {
        return ENV.equals(format);
    }

    boolean namedExplicitly() {
        return !name.isBlank();
    }

    boolean ownLocator() {
        return locator != InheritLocator.class;
    }

    boolean customDeserializer() {
        return isCustomDeserializer(deserializer);
    }

    boolean defaultDeserializer() {
        return isDefaultDeserializer(deserializer);
    }

    Object locatorInstance() {
        return Instances.of(locator);
    }

    Object deserializerInstance() {
        return Instances.of(deserializer);
    }

    Type deserializedType() {
        for (Class<?> type = deserializer; type != null && type != Object.class; type = type.getSuperclass()) {
            for (Type candidate : type.getGenericInterfaces()) {
                if (candidate instanceof ParameterizedType parameterized
                        && parameterized.getRawType() instanceof Class<?> raw
                        && raw.getPackageName().equals("io.github.magicsleeve.konfig.deserializer")) {
                    return parameterized.getActualTypeArguments()[0];
                }
            }
        }
        return Object.class;
    }
}
