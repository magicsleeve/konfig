package io.github.magicsleeve.konfig.schema;

import java.util.Objects;

public record TemplateMap(TemplateNode value, boolean nullable) implements TemplateNode {

    public static final String KEY = "$key";

    public TemplateMap {
        Objects.requireNonNull(value, "value");
    }

    public TemplateMap(TemplateNode value) {
        this(value, false);
    }
}
