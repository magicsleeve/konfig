package io.github.magicsleeve.konfig.schema;

import java.util.Objects;

public record TemplateDocument(String path, String format, Object root) {

    public TemplateDocument {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(root, "root");
    }
}
