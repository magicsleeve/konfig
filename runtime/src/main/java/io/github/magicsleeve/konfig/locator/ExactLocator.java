package io.github.magicsleeve.konfig.locator;

public final class ExactLocator extends NamingLocator {

    public static final ExactLocator INSTANCE = new ExactLocator();

    @Override
    public String name(String fieldName) {
        return fieldName;
    }
}
