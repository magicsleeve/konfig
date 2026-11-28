package io.github.emuggie.konfig.deserializer;

public interface PropertiesDeserializer<T> {

    T deserialize(Object value);
}
