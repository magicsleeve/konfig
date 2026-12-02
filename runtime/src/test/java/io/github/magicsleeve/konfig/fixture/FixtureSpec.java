package io.github.magicsleeve.konfig.fixture;

import io.github.magicsleeve.konfig.Konfig;

import io.github.magicsleeve.konfig.KonfigLoader;

@Konfig.Configuration
public class FixtureSpec {

    public KonfigLoader<FixtureConfig> fixtureConfig() {
        KonfigLoader.Builder<FixtureConfig> builder = Konfig.builder(FixtureConfig.class)
                .template("fixture.yaml");
        return builder.build().yaml("value: fixture");
    }

    public record FixtureConfig(String value) {
    }
}
