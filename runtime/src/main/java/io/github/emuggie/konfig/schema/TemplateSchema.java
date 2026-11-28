package io.github.emuggie.konfig.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public record TemplateSchema(
        TemplateObject root,
        Map<String, Set<String>> sourceFormats,
        Map<String, List<String>> duplicateKeys,
        Map<String, TemplateObject> formatRoots,
        Map<String, TemplateObject> rawFormatRoots,
        Map<String, TemplateScalar> environmentVariables) {

    public static final TemplateSchema EMPTY = new TemplateSchema(new TemplateObject(Map.of()));

    public TemplateSchema(TemplateObject root) {
        this(root, Map.of());
    }

    public TemplateSchema(TemplateObject root, Map<String, Set<String>> sourceFormats) {
        this(root, sourceFormats, Map.of(), Map.of(), Map.of(), Map.of());
    }

    public TemplateSchema {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(sourceFormats, "sourceFormats");
        Objects.requireNonNull(duplicateKeys, "duplicateKeys");
        Objects.requireNonNull(formatRoots, "formatRoots");
        Objects.requireNonNull(rawFormatRoots, "rawFormatRoots");
        Objects.requireNonNull(environmentVariables, "environmentVariables");
        sourceFormats = sourceFormats.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
        Map<String, List<String>> duplicates = new LinkedHashMap<>();
        duplicateKeys.forEach((key, templates) -> duplicates.put(key, List.copyOf(templates)));
        duplicateKeys = Collections.unmodifiableMap(duplicates);
        formatRoots = Map.copyOf(formatRoots);
        rawFormatRoots = Map.copyOf(rawFormatRoots);
        environmentVariables = Map.copyOf(environmentVariables);
    }

    public boolean isEmpty() {
        return root.fields().isEmpty() && environmentVariables.isEmpty();
    }
}
