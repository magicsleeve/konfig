package io.github.magicsleeve.konfig.locator;

import java.util.Locale;
import java.util.regex.Pattern;

public final class UpperSnakeCaseLocator extends NamingLocator {

    public static final UpperSnakeCaseLocator INSTANCE = new UpperSnakeCaseLocator();

    private static final Pattern ACRONYM_BOUNDARY = Pattern.compile("([A-Z]+)([A-Z][a-z])");
    private static final Pattern WORD_BOUNDARY = Pattern.compile("([a-z0-9])([A-Z])");

    @Override
    public String name(String fieldName) {
        String name = ACRONYM_BOUNDARY.matcher(fieldName).replaceAll("$1_$2");
        name = WORD_BOUNDARY.matcher(name).replaceAll("$1_$2");
        return name.toUpperCase(Locale.ROOT);
    }
}
