package io.github.emuggie.konfig.converter;

public final class SystemEnvDefaultConverter implements SystemEnvNameConverter {

    public static final SystemEnvDefaultConverter INSTANCE = new SystemEnvDefaultConverter();

    private SystemEnvDefaultConverter() {
    }

    @Override
    public String toSystemEnvName(String propertyName, String delimiter) {
        return DefaultSystemEnvNameConverter.INSTANCE.toSystemEnvName(propertyName, delimiter);
    }

    @Override
    public String toPropertyName(String systemEnvName, String delimiter) {
        return DefaultSystemEnvNameConverter.INSTANCE.toPropertyName(systemEnvName, delimiter);
    }
}
