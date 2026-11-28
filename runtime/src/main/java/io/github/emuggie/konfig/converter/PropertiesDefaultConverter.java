package io.github.emuggie.konfig.converter;

public final class PropertiesDefaultConverter implements PropertyNameConverter {

    public static final PropertiesDefaultConverter INSTANCE = new PropertiesDefaultConverter();

    private PropertiesDefaultConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return propertyName;
    }
}
