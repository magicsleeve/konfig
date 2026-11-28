package io.github.emuggie.konfig.configuration;

import io.github.emuggie.konfig.converter.ExactPropertyNameConverter;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import java.util.Objects;

public record JsonConfiguration(PropertyNameConverter converter) {

    public static final JsonConfiguration DEFAULT = new JsonConfiguration(ExactPropertyNameConverter.INSTANCE);

    public JsonConfiguration() {
        this(ExactPropertyNameConverter.INSTANCE);
    }

    public JsonConfiguration {
        Objects.requireNonNull(converter, "converter");
    }

    public String toPropertyName(String propertyKey) {
        return converter.toPropertyName(propertyKey, ".");
    }
}
