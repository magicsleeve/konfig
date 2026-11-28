package io.github.emuggie.konfig.deserializer;

public final class YamlDefaultDeserializer implements YamlDeserializer<Object> {

    public static final YamlDefaultDeserializer INSTANCE = new YamlDefaultDeserializer();

    private YamlDefaultDeserializer() {
    }

    @Override
    public Object deserialize(Object value) {
        return value;
    }
}
