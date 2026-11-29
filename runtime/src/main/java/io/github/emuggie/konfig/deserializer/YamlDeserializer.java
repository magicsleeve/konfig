package io.github.emuggie.konfig.deserializer;

import com.fasterxml.jackson.databind.JsonNode;

public interface YamlDeserializer<T> {

    T deserialize(JsonNode node);
}
