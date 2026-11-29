package org.example;

import io.github.emuggie.konfig.Konfig;
import io.github.emuggie.konfig.KonfigLoader;
import java.util.Map;
import org.example.model.ServerConfig;

@Konfig.Configuration
public class ExampleSpec {
    public KonfigLoader<?> generated() {
        return Konfig.builder()
                .templates("konfig/generated.yaml", "konfig/generated.json")
                .resource("defaults/generated.yaml")
                .resource("defaults/generated.json")
                .build();
    }

    public KonfigLoader<ServerConfig> server() {
        return Konfig.builder(ServerConfig.class)
                .templates("konfig/server.json", "konfig/server.env")
                .resource("defaults/server.json")
                .build();
    }

    @Konfig.Configuration(basePackage = "org.example.model.generated")
    public KonfigLoader<Map<String, Object>> serverMap() {
        return Konfig.<Map<String, Object>>builder()
                .className("ServerMapModel")
                .templates("konfig/map.yaml", "konfig/map.toml")
                .resource("defaults/map.yaml")
                .resource("defaults/map.toml")
                .build();
    }
}
