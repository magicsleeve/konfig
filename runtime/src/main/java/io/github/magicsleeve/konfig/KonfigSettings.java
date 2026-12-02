package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.deserializer.JsonDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.JsonDeserializer;
import io.github.magicsleeve.konfig.deserializer.PropertiesDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.PropertiesDeserializer;
import io.github.magicsleeve.konfig.deserializer.SystemEnvDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.SystemEnvDeserializer;
import io.github.magicsleeve.konfig.deserializer.TomlDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.TomlDeserializer;
import io.github.magicsleeve.konfig.deserializer.XmlDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.XmlDeserializer;
import io.github.magicsleeve.konfig.deserializer.YamlDefaultDeserializer;
import io.github.magicsleeve.konfig.deserializer.YamlDeserializer;
import io.github.magicsleeve.konfig.locator.ExactLocator;
import io.github.magicsleeve.konfig.locator.JsonLocator;
import io.github.magicsleeve.konfig.locator.NamingLocator;
import io.github.magicsleeve.konfig.locator.PropertiesLocator;
import io.github.magicsleeve.konfig.locator.TomlLocator;
import io.github.magicsleeve.konfig.locator.UpperSnakeCaseLocator;
import io.github.magicsleeve.konfig.locator.XmlLocator;
import io.github.magicsleeve.konfig.locator.YamlLocator;
import java.util.Objects;

public final class KonfigSettings {

    public final Json json = new Json();
    public final Yaml yaml = new Yaml();
    public final Toml toml = new Toml();
    public final Xml xml = new Xml();
    public final Properties properties = new Properties();
    public final SystemEnv systemEnv = new SystemEnv();

    KonfigSettings() {
    }

    KonfigSettings copy() {
        KonfigSettings copy = new KonfigSettings();
        copy.json.copyFrom(json);
        copy.yaml.copyFrom(yaml);
        copy.toml.copyFrom(toml);
        copy.xml.copyFrom(xml);
        copy.properties.copyFrom(properties);
        copy.systemEnv.copyFrom(systemEnv);
        return copy;
    }

    Object locator(String format) {
        return switch (format) {
            case "YAML" -> yaml.getLocator();
            case "JSON" -> json.getLocator();
            case "TOML" -> toml.getLocator();
            case "XML" -> xml.getLocator();
            case "PROPERTIES" -> properties.getLocator();
            default -> throw new IllegalArgumentException("Unsupported format " + format);
        };
    }

    Object deserializer(String format) {
        return switch (format) {
            case "YAML" -> yaml.getDeserializer();
            case "JSON" -> json.getDeserializer();
            case "TOML" -> toml.getDeserializer();
            case "XML" -> xml.getDeserializer();
            case "PROPERTIES" -> properties.getDeserializer();
            default -> systemEnv.getDeserializer();
        };
    }

    String propertiesDelimiter() {
        return properties.getDelimiter();
    }

    String environmentDelimiter() {
        return systemEnv.getDelimiter();
    }

    String toSystemEnvName(String propertyPath) {
        return String.join(systemEnv.getDelimiter(), systemEnv.getLocator().segments(propertyPath));
    }

    public abstract static class Format<L, D, S extends Format<L, D, S>> {

        private volatile L locator;
        private volatile D deserializer;

        private Format(L locator, D deserializer) {
            this.locator = locator;
            this.deserializer = deserializer;
        }

        public S setLocator(L locator) {
            this.locator = Objects.requireNonNull(locator, "locator");
            return self();
        }

        public S setDeserializer(D deserializer) {
            this.deserializer = Objects.requireNonNull(deserializer, "deserializer");
            return self();
        }

        public L getLocator() {
            return locator;
        }

        public D getDeserializer() {
            return deserializer;
        }

        void copyFrom(S source) {
            this.locator = source.getLocator();
            this.deserializer = source.getDeserializer();
        }

        abstract S self();
    }

    public static final class Json extends Format<JsonLocator, JsonDeserializer<?>, Json> {

        private Json() {
            super(ExactLocator.INSTANCE, JsonDefaultDeserializer.INSTANCE);
        }

        @Override
        Json self() {
            return this;
        }
    }

    public static final class Yaml extends Format<YamlLocator, YamlDeserializer<?>, Yaml> {

        private Yaml() {
            super(ExactLocator.INSTANCE, YamlDefaultDeserializer.INSTANCE);
        }

        @Override
        Yaml self() {
            return this;
        }
    }

    public static final class Toml extends Format<TomlLocator, TomlDeserializer<?>, Toml> {

        private Toml() {
            super(ExactLocator.INSTANCE, TomlDefaultDeserializer.INSTANCE);
        }

        @Override
        Toml self() {
            return this;
        }
    }

    public static final class Xml extends Format<XmlLocator, XmlDeserializer<?>, Xml> {

        private Xml() {
            super(ExactLocator.INSTANCE, XmlDefaultDeserializer.INSTANCE);
        }

        @Override
        Xml self() {
            return this;
        }
    }

    public static final class Properties
            extends Format<PropertiesLocator, PropertiesDeserializer<?>, Properties> {

        private volatile String delimiter = ".";

        private Properties() {
            super(ExactLocator.INSTANCE, PropertiesDefaultDeserializer.INSTANCE);
        }

        public Properties setDelimiter(String delimiter) {
            this.delimiter = Objects.requireNonNull(delimiter, "delimiter");
            return this;
        }

        public String getDelimiter() {
            return delimiter;
        }

        @Override
        void copyFrom(Properties source) {
            super.copyFrom(source);
            this.delimiter = source.getDelimiter();
        }

        @Override
        Properties self() {
            return this;
        }
    }

    public static final class SystemEnv
            extends Format<NamingLocator, SystemEnvDeserializer<?>, SystemEnv> {

        private volatile String delimiter = "_";

        private SystemEnv() {
            super(UpperSnakeCaseLocator.INSTANCE, SystemEnvDefaultDeserializer.INSTANCE);
        }

        public SystemEnv setDelimiter(String delimiter) {
            this.delimiter = Objects.requireNonNull(delimiter, "delimiter");
            return this;
        }

        public String getDelimiter() {
            return delimiter;
        }

        @Override
        void copyFrom(SystemEnv source) {
            super.copyFrom(source);
            this.delimiter = source.getDelimiter();
        }

        @Override
        SystemEnv self() {
            return this;
        }
    }
}
