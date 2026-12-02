package io.github.magicsleeve.konfig.schema;

import java.util.List;
import java.util.Objects;

public final class KonfigCompatibilityException extends RuntimeException {

    private final Class<?> targetClass;
    private final List<String> mismatches;

    public KonfigCompatibilityException(Class<?> targetClass, List<String> mismatches) {
        super("Class " + targetClass.getName() + " is not compatible with template: " + String.join("; ", mismatches));
        this.targetClass = Objects.requireNonNull(targetClass, "targetClass");
        this.mismatches = List.copyOf(Objects.requireNonNull(mismatches, "mismatches"));
    }

    public Class<?> targetClass() {
        return targetClass;
    }

    public List<String> mismatches() {
        return mismatches;
    }
}
