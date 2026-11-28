package io.github.emuggie.konfig;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectionOverrideTest {

    @Test
    void rejectsCollectionsProvidedByMoreThanOneSource() {
        Konfig.ValueObject.Builder<TagConfig> builder = Konfig.ValueObject.builder(TagConfig.class);
        builder.template("templates/collection/tags.yaml");
        builder.yaml.string("name: first\ntags: [a, b]\n");
        builder.yaml.string("tags: [c]\n");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("Collection 'tags' is already provided by an earlier source"));
    }

    @Test
    void allowsScalarOverridesNextToCollections() throws Exception {
        Konfig.ValueObject.Builder<TagConfig> builder = Konfig.ValueObject.builder(TagConfig.class);
        builder.template("templates/collection/tags.yaml");
        builder.yaml.string("name: first\ntags: [a, b]\n");
        builder.yaml.string("name: second\n");

        TagConfig config = builder.build().build();

        assertEquals("second", config.name());
        assertEquals(List.of("a", "b"), config.tags());
    }

    record TagConfig(String name, List<String> tags) {
    }
}
