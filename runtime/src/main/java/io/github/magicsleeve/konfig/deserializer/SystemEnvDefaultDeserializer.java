package io.github.magicsleeve.konfig.deserializer;

public final class SystemEnvDefaultDeserializer implements SystemEnvDeserializer<Object> {

    public static final SystemEnvDefaultDeserializer INSTANCE = new SystemEnvDefaultDeserializer();

    private SystemEnvDefaultDeserializer() {
    }

    @Override
    public Object deserialize(String value) {
        return value;
    }
}
