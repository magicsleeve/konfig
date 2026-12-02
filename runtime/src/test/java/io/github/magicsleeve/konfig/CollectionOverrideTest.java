package io.github.magicsleeve.konfig;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CollectionOverrideTest {

    @Test
    void laterSourcesReplaceCollections() throws Exception {
        KonfigLoader.Builder<TagConfig> builder = Konfig.builder(TagConfig.class);
        builder.template("templates/collection/tags.yaml");

        TagConfig config = builder.build().yaml("name: first\ntags: [a, b]\n").yaml("tags: [c]\n").build();

        assertEquals("first", config.name());
        assertEquals(List.of("c"), config.tags());
    }

    @Test
    void keepsCollectionsWhenLaterSourcesOnlyOverrideScalars() throws Exception {
        KonfigLoader.Builder<TagConfig> builder = Konfig.builder(TagConfig.class);
        builder.template("templates/collection/tags.yaml");

        TagConfig config = builder.build().yaml("name: first\ntags: [a, b]\n").yaml("name: second\n").build();

        assertEquals("second", config.name());
        assertEquals(List.of("a", "b"), config.tags());
    }

    record TagConfig(String name, List<String> tags) {
    }
}
