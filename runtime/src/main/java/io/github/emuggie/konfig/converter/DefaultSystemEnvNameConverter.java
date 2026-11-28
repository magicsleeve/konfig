package io.github.emuggie.konfig.converter;

import java.util.Locale;
import java.util.regex.Pattern;

public final class DefaultSystemEnvNameConverter implements SystemEnvNameConverter {

    public static final DefaultSystemEnvNameConverter INSTANCE = new DefaultSystemEnvNameConverter();

    private static final String SEPARATOR = "_";
    private static final Pattern ACRONYM_BOUNDARY = Pattern.compile("([A-Z]+)([A-Z][a-z])");
    private static final Pattern WORD_BOUNDARY = Pattern.compile("([a-z0-9])([A-Z])");

    private DefaultSystemEnvNameConverter() {
    }

    @Override
    public String toSystemEnvName(String propertyName, String delimiter) {
        String name = delimiter.isEmpty() ? propertyName : propertyName.replace(delimiter, SEPARATOR);
        name = ACRONYM_BOUNDARY.matcher(name).replaceAll("$1" + SEPARATOR + "$2");
        name = WORD_BOUNDARY.matcher(name).replaceAll("$1" + SEPARATOR + "$2");
        return name.toUpperCase(Locale.ROOT);
    }

    @Override
    public String toPropertyName(String systemEnvName, String delimiter) {
        return systemEnvName.toLowerCase(Locale.ROOT).replace(SEPARATOR, delimiter);
    }
}
