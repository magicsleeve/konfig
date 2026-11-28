package io.github.emuggie.konfig.schema;

import java.util.Objects;

public record TemplateScalar(TemplateScalarType type, Object sampleValue) implements TemplateNode {

    public TemplateScalar {
        Objects.requireNonNull(type, "type");
    }
}
