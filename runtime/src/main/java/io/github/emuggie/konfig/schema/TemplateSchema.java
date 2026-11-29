package io.github.emuggie.konfig.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record TemplateSchema(
        TemplateObject root,
        Map<String, TemplateObject> formatRoots,
        Map<String, TemplateScalar> environmentVariables,
        Map<String, Map<String, List<String>>> declarations,
        Map<String, KeyOrigin> origins,
        Map<String, List<String>> duplicateKeys,
        List<TemplateDocument> documents) {

    public static final TemplateSchema EMPTY = new TemplateSchema(
            new TemplateObject(Map.of()), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of());

    public TemplateSchema {
        Objects.requireNonNull(root, "root");
        formatRoots = Map.copyOf(Objects.requireNonNull(formatRoots, "formatRoots"));
        environmentVariables = Map.copyOf(Objects.requireNonNull(environmentVariables, "environmentVariables"));
        Map<String, Map<String, List<String>>> declarationCopy = new LinkedHashMap<>();
        Objects.requireNonNull(declarations, "declarations").forEach((format, keys) -> {
            Map<String, List<String>> keyCopy = new LinkedHashMap<>();
            keys.forEach((key, templates) -> keyCopy.put(key, List.copyOf(templates)));
            declarationCopy.put(format, Collections.unmodifiableMap(keyCopy));
        });
        declarations = Collections.unmodifiableMap(declarationCopy);
        origins = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(origins, "origins")));
        Map<String, List<String>> duplicates = new LinkedHashMap<>();
        Objects.requireNonNull(duplicateKeys, "duplicateKeys")
                .forEach((key, templates) -> duplicates.put(key, List.copyOf(templates)));
        duplicateKeys = Collections.unmodifiableMap(duplicates);
        documents = List.copyOf(Objects.requireNonNull(documents, "documents"));
    }

    public boolean isEmpty() {
        return formatRoots.values().stream().allMatch(object -> object.fields().isEmpty())
                && environmentVariables.isEmpty();
    }

    public List<TemplateDocument> documents(String format) {
        return documents.stream().filter(document -> document.format().equals(format)).toList();
    }

    public List<String> declaringTemplates(String format, String key) {
        return declarations.getOrDefault(format, Map.of()).getOrDefault(key, List.of());
    }
}
