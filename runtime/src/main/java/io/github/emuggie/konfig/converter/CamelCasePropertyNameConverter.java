package io.github.emuggie.konfig.converter;

import java.util.Locale;
import java.util.regex.Pattern;

public final class CamelCasePropertyNameConverter implements PropertyNameConverter {

    public static final CamelCasePropertyNameConverter INSTANCE = new CamelCasePropertyNameConverter();

    private CamelCasePropertyNameConverter() {
    }

    @Override
    public String toPropertyKey(String propertyName, String delimiter) {
        return transformSegments(propertyName, delimiter, this::toKebabCase);
    }

    @Override
    public String toPropertyName(String propertyKey, String delimiter) {
        return transformSegments(propertyKey, delimiter, this::toCamelCase);
    }

    private String transformSegments(String value, String delimiter, SegmentConverter converter) {
        if (delimiter.isEmpty()) {
            return converter.convert(value);
        }
        String[] segments = value.split(Pattern.quote(delimiter), -1);
        for (int i = 0; i < segments.length; i++) {
            segments[i] = converter.convert(segments[i]);
        }
        return String.join(delimiter, segments);
    }

    private String toCamelCase(String value) {
        StringBuilder result = new StringBuilder(value.length());
        boolean capitalize = false;
        boolean hasSeparator = value.chars().anyMatch(character ->
                character == '-' || character == '_' || Character.isWhitespace(character));
        String input = hasSeparator ? value.toLowerCase(Locale.ROOT) : value;
        for (char character : input.toCharArray()) {
            if (character == '-' || character == '_' || Character.isWhitespace(character)) {
                capitalize = result.length() > 0;
            } else {
                result.append(capitalize ? Character.toUpperCase(character) : character);
                capitalize = false;
            }
        }
        return result.toString();
    }

    private String toKebabCase(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (Character.isUpperCase(character)
                    && i > 0
                    && (Character.isLowerCase(value.charAt(i - 1))
                            || Character.isDigit(value.charAt(i - 1))
                            || (Character.isUpperCase(value.charAt(i - 1))
                                    && i + 1 < value.length()
                                    && Character.isLowerCase(value.charAt(i + 1))))) {
                result.append('-');
            }
            result.append(Character.toLowerCase(character));
        }
        return result.toString();
    }

    @FunctionalInterface
    private interface SegmentConverter {
        String convert(String value);
    }
}
