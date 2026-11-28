package io.github.emuggie.konfig;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

record FieldKey(String format, String name, boolean relative) {

    static final String ENV = "ENV";

    static FieldKey of(Field field) {
        List<FieldKey> keys = new ArrayList<>();
        Konfig.Json json = field.getAnnotation(Konfig.Json.class);
        if (json != null) {
            keys.add(new FieldKey("JSON", json.name(), json.relative()));
        }
        Konfig.Yaml yaml = field.getAnnotation(Konfig.Yaml.class);
        if (yaml != null) {
            keys.add(new FieldKey("YAML", yaml.name(), yaml.relative()));
        }
        Konfig.Toml toml = field.getAnnotation(Konfig.Toml.class);
        if (toml != null) {
            keys.add(new FieldKey("TOML", toml.name(), toml.relative()));
        }
        Konfig.Xml xml = field.getAnnotation(Konfig.Xml.class);
        if (xml != null) {
            keys.add(new FieldKey("XML", xml.name(), xml.relative()));
        }
        Konfig.Properties properties = field.getAnnotation(Konfig.Properties.class);
        if (properties != null) {
            keys.add(new FieldKey("PROPERTIES", properties.name(), properties.relative()));
        }
        Konfig.SystemEnv systemEnv = field.getAnnotation(Konfig.SystemEnv.class);
        if (systemEnv != null) {
            keys.add(new FieldKey(ENV, systemEnv.name(), false));
        }
        if (keys.size() > 1) {
            throw new IllegalArgumentException("Field " + field.getDeclaringClass().getName() + "." + field.getName()
                    + " declares more than one key annotation");
        }
        if (keys.isEmpty()) {
            return null;
        }
        FieldKey key = keys.getFirst();
        if (key.name().isBlank()) {
            throw new IllegalArgumentException("Field " + field.getDeclaringClass().getName() + "." + field.getName()
                    + " declares a blank key name");
        }
        return key;
    }

    static boolean isAnnotated(Field field) {
        return field.isAnnotationPresent(Konfig.Json.class)
                || field.isAnnotationPresent(Konfig.Yaml.class)
                || field.isAnnotationPresent(Konfig.Toml.class)
                || field.isAnnotationPresent(Konfig.Xml.class)
                || field.isAnnotationPresent(Konfig.Properties.class)
                || field.isAnnotationPresent(Konfig.SystemEnv.class);
    }

    boolean environment() {
        return ENV.equals(format);
    }

    String templateKey(String parentKey) {
        if (!relative || parentKey.isEmpty()) {
            return name;
        }
        return parentKey + "." + name;
    }
}
