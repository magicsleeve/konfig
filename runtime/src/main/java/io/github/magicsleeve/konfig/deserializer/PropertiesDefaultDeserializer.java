package io.github.magicsleeve.konfig.deserializer;

public final class PropertiesDefaultDeserializer implements PropertiesDeserializer<Object> {

    public static final PropertiesDefaultDeserializer INSTANCE = new PropertiesDefaultDeserializer();

    private PropertiesDefaultDeserializer() {
    }

    @Override
    public Object deserialize(Object value) {
        return value;
    }
}
