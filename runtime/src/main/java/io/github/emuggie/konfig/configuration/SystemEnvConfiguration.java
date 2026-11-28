package io.github.emuggie.konfig.configuration;

import io.github.emuggie.konfig.converter.DefaultSystemEnvNameConverter;
import io.github.emuggie.konfig.converter.SystemEnvNameConverter;
import java.util.Objects;

public record SystemEnvConfiguration(String delimiter, SystemEnvNameConverter converter) {

    public static final SystemEnvConfiguration DEFAULT =
            new SystemEnvConfiguration("_", DefaultSystemEnvNameConverter.INSTANCE);

    public SystemEnvConfiguration {
        Objects.requireNonNull(delimiter, "delimiter");
        Objects.requireNonNull(converter, "converter");
    }

    public String toSystemEnvName(String propertyName) {
        return converter.toSystemEnvName(propertyName, delimiter);
    }

    public String toPropertyName(String systemEnvName) {
        return converter.toPropertyName(systemEnvName, delimiter);
    }
}
