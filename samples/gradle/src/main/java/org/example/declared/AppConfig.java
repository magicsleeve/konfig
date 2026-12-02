package org.example.declared;

import io.github.magicsleeve.konfig.Konfig;
import java.time.LocalDate;
import java.util.List;

public record AppConfig(
        Server server,
        Worker worker,
        @Konfig.Json(deserializer = DatabaseUrlDeserializer.class) Database database,
        List<Feature> features,
        @Konfig.Properties(name = "limits.requests-per-second") int requestsPerSecond,
        @Konfig.Yaml(name = "maintenance.date", deserializer = SlashDateDeserializer.class) LocalDate maintenanceDate) {

    public record Server(String host, int port, int maxConnections, String region) {
    }

    public record Worker(int parallelism, int queueCapacity) {
    }

    public record Database(
            String host,
            int port,
            String name,
            @Konfig.SystemEnv(name = "DB_PASSWORD") String password) {
    }

    public record Feature(String name, boolean enabled) {
    }
}
