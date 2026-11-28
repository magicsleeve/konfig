package org.example;

import io.github.emuggie.konfig.Konfig;
import java.util.Map;
import org.example.model.ServerConfig;

@Konfig.Configuration
public class ExampleSpec {
    public Konfig.ValueObject<?> generated() {
        return Konfig.ValueObject.builder()
                .templates(
                        "konfig/generated.yaml",
                        "konfig/generated.json",
                        "konfig/generated.toml",
                        "konfig/generated.properties",
                        "konfig/generated.xml")
                .build();
    }

    public Konfig.ValueObject<ServerConfig> server() {
        return Konfig.ValueObject.builder(ServerConfig.class)
                .templates(
                        "konfig/server.yaml",
                        "konfig/server.json",
                        "konfig/server.toml",
                        "konfig/server.properties",
                        "konfig/server.xml",
                        "konfig/server.env")
                .build();
    }

    public Konfig.ValueObject<Map<String, Object>> serverMap() {
        return Konfig.ValueObject.<Map<String, Object>>builder()
                .className("ServerMapModel")
                .templates("konfig/map.yaml", "konfig/map.json", "konfig/map.toml", "konfig/map.properties", "konfig/map.xml")
                .build();
    }
}
