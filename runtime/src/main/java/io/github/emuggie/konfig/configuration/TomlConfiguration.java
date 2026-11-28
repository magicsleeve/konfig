package io.github.emuggie.konfig.configuration;

import io.github.emuggie.konfig.converter.ExactPropertyNameConverter;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import java.util.Objects;

public record TomlConfiguration(PropertyNameConverter converter) {

    public static final TomlConfiguration DEFAULT = new TomlConfiguration(ExactPropertyNameConverter.INSTANCE);

    public TomlConfiguration() {
        this(ExactPropertyNameConverter.INSTANCE);
    }

    public TomlConfiguration {
        Objects.requireNonNull(converter, "converter");
    }

    public String toPropertyName(String propertyKey) {
        return converter.toPropertyName(propertyKey, ".");
    }
}
