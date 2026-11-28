package io.github.emuggie.konfig;

import io.github.emuggie.konfig.converter.JsonDefaultConverter;
import io.github.emuggie.konfig.converter.PropertiesDefaultConverter;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import io.github.emuggie.konfig.converter.SystemEnvDefaultConverter;
import io.github.emuggie.konfig.converter.SystemEnvNameConverter;
import io.github.emuggie.konfig.converter.TomlDefaultConverter;
import io.github.emuggie.konfig.converter.XmlDefaultConverter;
import io.github.emuggie.konfig.converter.YamlDefaultConverter;
import io.github.emuggie.konfig.deserializer.JsonDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.PropertiesDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.SystemEnvDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.TomlDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.XmlDefaultDeserializer;
import io.github.emuggie.konfig.deserializer.YamlDefaultDeserializer;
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
        Class<?> converter,
        Class<?> deserializer) {

    static final String ENV = "ENV";

    private static final Set<Class<?>> DEFAULT_CONVERTERS = Set.of(
            JsonDefaultConverter.class,
            YamlDefaultConverter.class,
            TomlDefaultConverter.class,
            XmlDefaultConverter.class,
            PropertiesDefaultConverter.class,
            SystemEnvDefaultConverter.class);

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
            keys.add(new FieldKey("JSON", json.name(), json.relative(), json.converter(), json.deserializer()));
        }
        Konfig.Yaml yaml = field.getAnnotation(Konfig.Yaml.class);
        if (yaml != null) {
            keys.add(new FieldKey("YAML", yaml.name(), yaml.relative(), yaml.converter(), yaml.deserializer()));
        }
        Konfig.Toml toml = field.getAnnotation(Konfig.Toml.class);
        if (toml != null) {
            keys.add(new FieldKey("TOML", toml.name(), toml.relative(), toml.converter(), toml.deserializer()));
        }
        Konfig.Xml xml = field.getAnnotation(Konfig.Xml.class);
        if (xml != null) {
            keys.add(new FieldKey("XML", xml.name(), xml.relative(), xml.converter(), xml.deserializer()));
        }
        Konfig.Properties properties = field.getAnnotation(Konfig.Properties.class);
        if (properties != null) {
            keys.add(new FieldKey("PROPERTIES", properties.name(), properties.relative(), properties.converter(),
                    properties.deserializer()));
        }
        Konfig.SystemEnv systemEnv = field.getAnnotation(Konfig.SystemEnv.class);
        if (systemEnv != null) {
            keys.add(new FieldKey(ENV, systemEnv.name(), false, systemEnv.converter(), systemEnv.deserializer()));
        }
        if (keys.size() > 1) {
            throw new IllegalArgumentException("Field " + field.getDeclaringClass().getName() + "." + field.getName()
                    + " declares more than one key annotation");
        }
        return keys.isEmpty() ? null : keys.getFirst();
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

    boolean customConverter() {
        return !DEFAULT_CONVERTERS.contains(converter);
    }

    boolean customDeserializer() {
        return !DEFAULT_DESERIALIZERS.contains(deserializer);
    }

    PropertyNameConverter propertyNameConverter() {
        return (PropertyNameConverter) Instances.of(converter);
    }

    SystemEnvNameConverter systemEnvNameConverter() {
        return (SystemEnvNameConverter) Instances.of(converter);
    }

    Object deserializerInstance() {
        return Instances.of(deserializer);
    }

    Type deserializedType() {
        for (Class<?> type = deserializer; type != null && type != Object.class; type = type.getSuperclass()) {
            for (Type candidate : type.getGenericInterfaces()) {
                if (candidate instanceof ParameterizedType parameterized
                        && parameterized.getRawType() instanceof Class<?> raw
                        && raw.getPackageName().equals("io.github.emuggie.konfig.deserializer")) {
                    return parameterized.getActualTypeArguments()[0];
                }
            }
        }
        return Object.class;
    }
}
