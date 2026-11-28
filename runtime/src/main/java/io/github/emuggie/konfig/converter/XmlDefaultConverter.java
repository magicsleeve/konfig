package io.github.emuggie.konfig.converter;

public final class XmlDefaultConverter implements PropertyNameConverter {

    public static final XmlDefaultConverter INSTANCE = new XmlDefaultConverter();

    private XmlDefaultConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return propertyName;
    }
}
