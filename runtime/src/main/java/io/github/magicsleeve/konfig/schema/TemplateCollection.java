package io.github.magicsleeve.konfig.schema;

import java.util.Objects;

public record TemplateCollection(TemplateNode element) implements TemplateNode {

    public TemplateCollection {
        Objects.requireNonNull(element, "element");
    }
}
