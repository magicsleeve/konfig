package io.github.emuggie.konfig.fixture;

import io.github.emuggie.konfig.Konfig;

import io.github.emuggie.konfig.KonfigLoader;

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
