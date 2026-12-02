package org.example.plain;

import io.github.magicsleeve.konfig.Konfig;
import java.time.LocalDate;

public record AppConfig(
        Server server,
        Worker worker,
        @Konfig.Json(deserializer = DatabaseUrlDeserializer.class) Database database,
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
}
