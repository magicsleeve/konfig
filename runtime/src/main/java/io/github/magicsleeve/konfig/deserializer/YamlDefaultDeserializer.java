package io.github.magicsleeve.konfig.deserializer;

import com.fasterxml.jackson.databind.JsonNode;

public final class YamlDefaultDeserializer implements YamlDeserializer<Object> {

    public static final YamlDefaultDeserializer INSTANCE = new YamlDefaultDeserializer();

    private YamlDefaultDeserializer() {
    }

    @Override
    public Object deserialize(JsonNode node) {
        return JsonDefaultDeserializer.INSTANCE.deserialize(node);
    }
}
