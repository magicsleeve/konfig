package io.github.magicsleeve.konfig;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.magicsleeve.konfig.deserializer.JsonDeserializer;
import io.github.magicsleeve.konfig.schema.KonfigCompatibilityException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MixinTest {

    @Test
    void combinesDeserializedObjectWithAnnotatedPropertiesFromOtherKeys() throws Exception {
        KonfigLoader.Builder<Holder> builder = Konfig.builder(Holder.class);
        builder.template("templates/mixin/app.json");

        Holder holder = builder.build()
                .json("{\"data\":{\"id\":\"1\",\"name\":\"first\"},\"extra\":{\"label\":\"tagged\"}}")
                .build();

        assertEquals(new Data("1", "first", "tagged"), holder.data());
    }

    @Test
    void rejectsAnnotatedPropertiesInsideTheDeserializedSubtree() {
        KonfigLoader.Builder<ConflictHolder> builder = Konfig.builder(ConflictHolder.class);
        builder.template("templates/mixin/app.json");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("is inside 'data'"), exception.getMessage());
        assertTrue(exception.getMessage().contains("with its deserializer"), exception.getMessage());
    }

    record Holder(@Konfig.Json(deserializer = DataNode.class) Data data) {
    }

    record Data(String id, String name, @Konfig.Json(name = "extra.label", relative = false) String label) {
    }

    record ConflictHolder(@Konfig.Json(deserializer = ConflictNode.class) ConflictData data, Extra extra) {
    }

    record ConflictData(String id, @Konfig.Json(name = "data.name", relative = false) String name) {
    }

    record Extra(String label) {
    }

    static final class DataNode implements JsonDeserializer<Data> {
        @Override
        public Data deserialize(JsonNode node) {
            return new Data(node.get("id").asText(), node.get("name").asText(), null);
        }
    }

    static final class ConflictNode implements JsonDeserializer<ConflictData> {
        @Override
        public ConflictData deserialize(JsonNode node) {
            return new ConflictData(node.get("id").asText(), null);
        }
    }
}
