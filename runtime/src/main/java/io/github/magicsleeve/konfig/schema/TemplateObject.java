package io.github.magicsleeve.konfig.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public record TemplateObject(Map<String, TemplateNode> fields) implements TemplateNode {

    public TemplateObject {
        Objects.requireNonNull(fields, "fields");
        fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }
}
