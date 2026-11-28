package io.github.emuggie.konfig.converter;

public interface PropertyNameConverter {

    String toPropertyKey(String propertyName, String delimiter);
}
