package io.github.emuggie.konfig.schema;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.List;

public record TemplateSchema(
        TemplateObject root, Map<String, Set<String>> sourceFormats, List<String> duplicateKeys) {

    public static final TemplateSchema EMPTY = new TemplateSchema(new TemplateObject(Map.of()), Map.of(), List.of());

    public TemplateSchema(TemplateObject root) {
        this(root, Map.of(), List.of());
    }

    public TemplateSchema(TemplateObject root, Map<String, Set<String>> sourceFormats) {
        this(root, sourceFormats, List.of());
    }

    public TemplateSchema {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(sourceFormats, "sourceFormats");
        Objects.requireNonNull(duplicateKeys, "duplicateKeys");
        sourceFormats = sourceFormats.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
        duplicateKeys = List.copyOf(duplicateKeys);
    }
}
