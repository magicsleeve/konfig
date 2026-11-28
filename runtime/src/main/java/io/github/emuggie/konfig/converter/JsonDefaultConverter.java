package io.github.emuggie.konfig.converter;

public final class JsonDefaultConverter implements PropertyNameConverter {

    public static final JsonDefaultConverter INSTANCE = new JsonDefaultConverter();

    private JsonDefaultConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return propertyName;
    }
}
