package io.github.emuggie.konfig.converter;

public final class YamlDefaultConverter implements PropertyNameConverter {

    public static final YamlDefaultConverter INSTANCE = new YamlDefaultConverter();

    private YamlDefaultConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return propertyName;
    }
}
