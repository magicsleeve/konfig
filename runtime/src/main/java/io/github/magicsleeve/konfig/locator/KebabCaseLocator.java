package io.github.magicsleeve.konfig.locator;

public final class KebabCaseLocator extends NamingLocator {

    public static final KebabCaseLocator INSTANCE = new KebabCaseLocator();

    @Override
    public String name(String fieldName) {
        StringBuilder result = new StringBuilder(fieldName.length());
        for (int i = 0; i < fieldName.length(); i++) {
            char character = fieldName.charAt(i);
            if (Character.isUpperCase(character)
                    && i > 0
                    && (Character.isLowerCase(fieldName.charAt(i - 1))
                            || Character.isDigit(fieldName.charAt(i - 1))
                            || (Character.isUpperCase(fieldName.charAt(i - 1))
                                    && i + 1 < fieldName.length()
                                    && Character.isLowerCase(fieldName.charAt(i + 1))))) {
                result.append('-');
            }
            result.append(Character.toLowerCase(character));
        }
        return result.toString();
    }
}
