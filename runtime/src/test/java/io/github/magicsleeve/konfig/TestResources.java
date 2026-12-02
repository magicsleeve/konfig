package io.github.magicsleeve.konfig;

import java.net.URISyntaxException;
import java.nio.file.Path;

final class TestResources {

    private TestResources() {
    }

    static Path path(String name) throws URISyntaxException {
        var resource = TestResources.class.getResource(name);
        if (resource == null) {
            throw new IllegalArgumentException("Missing test resource " + name);
        }
        return Path.of(resource.toURI());
    }
}
