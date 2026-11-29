package io.github.emuggie.konfig.locator;

import java.util.Map;

@FunctionalInterface
public interface PropertiesLocator {

    String locate(String propertyPath, Map<String, String> properties);
}
