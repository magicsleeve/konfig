package org.example.shop.support;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.emuggie.konfig.deserializer.JsonDeserializer;
import java.time.Duration;

public final class DurationDeserializer implements JsonDeserializer<Duration> {

    @Override
    public Duration deserialize(JsonNode node) {
        return Duration.parse(node.asText());
    }
}
