package io.github.emuggie.konfig.converter;

public interface SystemEnvNameConverter {

    String toSystemEnvName(String propertyName, String delimiter);

    String toPropertyName(String systemEnvName, String delimiter);
}
