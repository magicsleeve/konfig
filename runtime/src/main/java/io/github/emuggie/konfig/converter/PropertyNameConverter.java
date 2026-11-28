package io.github.emuggie.konfig.converter;

public interface PropertyNameConverter {

    String toPropertyKey(String propertyName, String delimiter);

    String toPropertyName(String propertyKey, String delimiter);
}
