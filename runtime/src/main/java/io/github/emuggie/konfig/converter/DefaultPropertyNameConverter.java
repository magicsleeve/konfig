package io.github.emuggie.konfig.converter;

public final class DefaultPropertyNameConverter implements PropertyNameConverter {

    public static final DefaultPropertyNameConverter INSTANCE = new DefaultPropertyNameConverter();

    private DefaultPropertyNameConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return delimiter.isEmpty() ? propertyName : propertyName.replace(".", delimiter);
    }

    @Override
    public String toPropertyName(String propertyKey, String delimiter) {
        return delimiter.isEmpty() ? propertyKey : propertyKey.replace(delimiter, ".");
    }
}
