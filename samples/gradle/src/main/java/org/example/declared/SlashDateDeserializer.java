package org.example.declared;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.magicsleeve.konfig.deserializer.YamlDeserializer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public final class SlashDateDeserializer implements YamlDeserializer<LocalDate> {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    @Override
    public LocalDate deserialize(JsonNode node) {
        return LocalDate.parse(node.asText(), FORMAT);
    }
}
