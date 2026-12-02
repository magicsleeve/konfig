package io.github.magicsleeve.konfig.locator;

import org.w3c.dom.Element;

@FunctionalInterface
public interface XmlLocator {

    Element locate(String propertyPath, Element root);
}
