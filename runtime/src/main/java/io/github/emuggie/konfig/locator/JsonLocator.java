package io.github.emuggie.konfig.locator;

import com.fasterxml.jackson.databind.JsonNode;

@FunctionalInterface
public interface JsonLocator {

    JsonNode locate(String propertyPath, JsonNode root);
}
