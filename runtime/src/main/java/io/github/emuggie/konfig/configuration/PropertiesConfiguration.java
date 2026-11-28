package io.github.emuggie.konfig.configuration;

import io.github.emuggie.konfig.converter.DefaultPropertyNameConverter;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import java.util.Objects;

public record PropertiesConfiguration(String delimiter, PropertyNameConverter converter) {

    public static final PropertiesConfiguration DEFAULT =
            new PropertiesConfiguration(".", DefaultPropertyNameConverter.INSTANCE);

    public PropertiesConfiguration() {
        this(".", DefaultPropertyNameConverter.INSTANCE);
    }

    public PropertiesConfiguration {
        Objects.requireNonNull(delimiter, "delimiter");
        Objects.requireNonNull(converter, "converter");
    }

    public String toPropertyKey(String propertyName) {
        return converter.toPropertyKey(propertyName, delimiter);
    }

    public String toPropertyName(String propertyKey) {
        return converter.toPropertyName(propertyKey, delimiter);
    }
}
