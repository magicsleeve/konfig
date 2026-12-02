package io.github.magicsleeve.konfig.deserializer;

import com.fasterxml.jackson.databind.JsonNode;

public final class TomlDefaultDeserializer implements TomlDeserializer<Object> {

    public static final TomlDefaultDeserializer INSTANCE = new TomlDefaultDeserializer();

    private TomlDefaultDeserializer() {
    }

    @Override
    public Object deserialize(JsonNode node) {
        return JsonDefaultDeserializer.INSTANCE.deserialize(node);
    }
}
