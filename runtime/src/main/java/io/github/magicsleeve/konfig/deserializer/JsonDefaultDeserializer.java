package io.github.magicsleeve.konfig.deserializer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class JsonDefaultDeserializer implements JsonDeserializer<Object> {

    public static final JsonDefaultDeserializer INSTANCE = new JsonDefaultDeserializer();

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonDefaultDeserializer() {
    }

    @Override
    public Object deserialize(JsonNode node) {
        return MAPPER.convertValue(node, Object.class);
    }
}
