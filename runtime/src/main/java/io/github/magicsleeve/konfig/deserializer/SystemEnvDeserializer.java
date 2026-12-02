package io.github.magicsleeve.konfig.deserializer;

public interface SystemEnvDeserializer<T> {

    T deserialize(String value);
}
