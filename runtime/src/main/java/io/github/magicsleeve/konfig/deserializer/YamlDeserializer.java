package io.github.magicsleeve.konfig.deserializer;

import com.fasterxml.jackson.databind.JsonNode;

public interface YamlDeserializer<T> {

    T deserialize(JsonNode node);
}
