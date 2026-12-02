package io.github.magicsleeve.konfig.locator;

import com.fasterxml.jackson.databind.JsonNode;

@FunctionalInterface
public interface YamlLocator {

    JsonNode locate(String propertyPath, JsonNode root);
}
