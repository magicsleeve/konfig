package io.github.emuggie.konfig.configuration;

import io.github.emuggie.konfig.converter.DefaultPropertyNameConverter;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import java.util.Objects;

public record XmlConfiguration(PropertyNameConverter converter) {

    public static final XmlConfiguration DEFAULT = new XmlConfiguration(DefaultPropertyNameConverter.INSTANCE);

    public XmlConfiguration() {
        this(DefaultPropertyNameConverter.INSTANCE);
    }

    public XmlConfiguration {
        Objects.requireNonNull(converter, "converter");
    }

    public String toPropertyKey(String propertyName) {
        return converter.toPropertyKey(propertyName, ".");
    }
}
