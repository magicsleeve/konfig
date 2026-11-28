package io.github.emuggie.konfig.configuration;

import io.github.emuggie.konfig.converter.ExactPropertyNameConverter;
import io.github.emuggie.konfig.converter.PropertyNameConverter;
import java.util.Objects;

public record YamlConfiguration(PropertyNameConverter converter) {

    public static final YamlConfiguration DEFAULT = new YamlConfiguration(ExactPropertyNameConverter.INSTANCE);

    public YamlConfiguration() {
        this(ExactPropertyNameConverter.INSTANCE);
    }

    public YamlConfiguration {
        Objects.requireNonNull(converter, "converter");
    }

    public String toPropertyName(String propertyKey) {
        return converter.toPropertyName(propertyKey, ".");
    }
}
