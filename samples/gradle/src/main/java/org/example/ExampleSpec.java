package org.example;

import io.github.emuggie.konfig.Konfig;
import java.util.Map;
import org.example.model.ServerConfig;

@Konfig.Configuration
public class ExampleSpec {
    public Konfig.ValueObject<?> generated() {
        return Konfig.ValueObject.builder()
                .templates("konfig/generated.yaml", "konfig/generated.json")
                .build();
    }

    public Konfig.ValueObject<ServerConfig> server() {
        return Konfig.ValueObject.builder(ServerConfig.class)
                .templates("konfig/server.json", "konfig/server.env")
                .build();
    }

    @Konfig.Configuration(basePackage = "org.example.model.generated")
    public Konfig.ValueObject<Map<String, Object>> serverMap() {
        return Konfig.ValueObject.<Map<String, Object>>builder()
                .className("ServerMapModel")
                .templates("konfig/map.yaml", "konfig/map.toml")
                .build();
    }
}
