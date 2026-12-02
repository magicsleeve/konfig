package io.github.magicsleeve.konfig.deserializer;

public interface PropertiesDeserializer<T> {

    T deserialize(Object value);
}
