package org.example.shop.model;

import io.github.emuggie.konfig.Konfig;
import java.util.List;

public record PlatformConfig(
        List<FeatureFlag> features,
        Database database,
        Cache cache,
        @Konfig.SystemEnv(name = "DB_PASSWORD") String dbPassword,
        @Konfig.SystemEnv(name = "API_KEY") String apiKey,
        @Konfig.Properties(name = "rate.limit") int rateLimit,
        @Konfig.Properties(name = "rate.burst") int rateBurst,
        @Konfig.Toml(name = "database.url", relative = false) String primaryUrl) {

    public record FeatureFlag(String name, boolean enabled, int rollout) {
    }

    public record Database(String url, int poolSize, long maxLifetimeMillis) {
    }

    public record Cache(int ttlSeconds, List<String> nodes) {
    }
}
