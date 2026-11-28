package io.github.emuggie.konfig.deserializer;

public interface SystemEnvDeserializer<T> {

    T deserialize(String value);
}
