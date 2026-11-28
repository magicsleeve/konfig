package io.github.emuggie.konfig.deserializer;

public interface YamlDeserializer<T> {

    T deserialize(Object value);
}
