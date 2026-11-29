package io.github.emuggie.konfig.locator;

import org.w3c.dom.Element;

@FunctionalInterface
public interface XmlLocator {

    Element locate(String propertyPath, Element root);
}
