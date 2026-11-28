package io.github.emuggie.konfig.converter;

public final class TomlDefaultConverter implements PropertyNameConverter {

    public static final TomlDefaultConverter INSTANCE = new TomlDefaultConverter();

    private TomlDefaultConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return propertyName;
    }
}
