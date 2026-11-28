package io.github.emuggie.konfig.schema;

import java.util.Objects;

public record KeyOrigin(String format, String key) {

    public KeyOrigin {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(key, "key");
    }
}
