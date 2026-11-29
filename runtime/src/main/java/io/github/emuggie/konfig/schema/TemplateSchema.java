package io.github.emuggie.konfig.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record TemplateSchema(
        Map<String, TemplateObject> formatRoots,
        Map<String, TemplateScalar> environmentVariables,
        Map<String, Map<String, List<String>>> declarations,
        List<TemplateDocument> documents) {

    public static final TemplateSchema EMPTY = new TemplateSchema(Map.of(), Map.of(), Map.of(), List.of());

    public TemplateSchema {
        formatRoots = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(formatRoots, "formatRoots")));
        environmentVariables = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(environmentVariables, "environmentVariables")));
        Map<String, Map<String, List<String>>> declarationCopy = new LinkedHashMap<>();
        Objects.requireNonNull(declarations, "declarations").forEach((format, keys) -> {
            Map<String, List<String>> keyCopy = new LinkedHashMap<>();
            keys.forEach((key, templates) -> keyCopy.put(key, List.copyOf(templates)));
            declarationCopy.put(format, Collections.unmodifiableMap(keyCopy));
        });
        declarations = Collections.unmodifiableMap(declarationCopy);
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
