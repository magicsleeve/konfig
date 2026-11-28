package io.github.emuggie.konfig.converter;

public final class ExactPropertyNameConverter implements PropertyNameConverter {

    public static final ExactPropertyNameConverter INSTANCE = new ExactPropertyNameConverter();

    private ExactPropertyNameConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return propertyName;
    }

    @Override
    public String toPropertyName(String propertyKey, String delimiter) {
        return propertyKey;
    }
}
