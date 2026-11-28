package io.github.emuggie.konfig.deserializer;

public interface TomlDeserializer<T> {

    T deserialize(Object value);
}
