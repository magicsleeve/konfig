package org.example.declared;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.magicsleeve.konfig.deserializer.JsonDeserializer;
import java.net.URI;

public final class DatabaseUrlDeserializer implements JsonDeserializer<AppConfig.Database> {

    @Override
    public AppConfig.Database deserialize(JsonNode node) {
        URI url = URI.create(node.asText());
        return new AppConfig.Database(url.getHost(), url.getPort(), url.getPath().substring(1), null);
    }
}
