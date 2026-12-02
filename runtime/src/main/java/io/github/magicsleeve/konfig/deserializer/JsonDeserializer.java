package io.github.magicsleeve.konfig.deserializer;

import com.fasterxml.jackson.databind.JsonNode;

public interface JsonDeserializer<T> {

    T deserialize(JsonNode node);
}
