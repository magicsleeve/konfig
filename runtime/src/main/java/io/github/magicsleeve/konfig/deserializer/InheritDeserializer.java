package io.github.magicsleeve.konfig.deserializer;

import com.fasterxml.jackson.databind.JsonNode;
import org.w3c.dom.Element;

public final class InheritDeserializer implements JsonDeserializer<Object>, YamlDeserializer<Object>,
        TomlDeserializer<Object>, XmlDeserializer<Object>, PropertiesDeserializer<Object>,
        SystemEnvDeserializer<Object> {

    private InheritDeserializer() {
    }

    @Override
    public Object deserialize(JsonNode node) {
        throw new UnsupportedOperationException("InheritDeserializer only marks the configured deserializer");
    }

    @Override
    public Object deserialize(Element element) {
        throw new UnsupportedOperationException("InheritDeserializer only marks the configured deserializer");
    }

    @Override
    public Object deserialize(Object value) {
        throw new UnsupportedOperationException("InheritDeserializer only marks the configured deserializer");
    }

    @Override
    public Object deserialize(String value) {
        throw new UnsupportedOperationException("InheritDeserializer only marks the configured deserializer");
    }
}
