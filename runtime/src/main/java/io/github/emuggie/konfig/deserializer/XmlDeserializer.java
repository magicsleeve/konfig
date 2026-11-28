package io.github.emuggie.konfig.deserializer;

import org.w3c.dom.Element;

public interface XmlDeserializer<T> {

    T deserialize(Element element);
}
