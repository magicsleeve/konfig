package io.github.emuggie.konfig.schema;

import java.util.Objects;

public record TemplateMap(TemplateNode value) implements TemplateNode {

    public static final String KEY = "$key";

    public TemplateMap {
        Objects.requireNonNull(value, "value");
    }
}
