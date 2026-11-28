package org.example;

import java.util.Map;
import org.example.konfig.ExampleSpec;
import org.example.model.ServerConfig;

public class Main {
    public static void main(String[] args) throws Exception {
        var generated = ExampleSpec.generated()
                .resource("konfig/generated.yaml")
                .resource("konfig/generated.json")
                .resource("config/generated-override.json")
                .build();
        ServerConfig server = ExampleSpec.server()
                .resource("konfig/server.json")
                .resource("config/server-override.json")
                .env()
                .build();
        Map<String, Object> serverMap = ExampleSpec.serverMap()
                .resource("konfig/map.yaml")
                .resource("konfig/map.toml")
                .resource("config/map-override.toml")
                .build();

        System.out.println("Generated wildcard type: " + generated);
        System.out.println("Declared record type: " + server);
        System.out.println("Map: " + serverMap);
    }
}
