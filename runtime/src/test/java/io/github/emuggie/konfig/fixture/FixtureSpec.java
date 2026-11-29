package io.github.emuggie.konfig.fixture;

import io.github.emuggie.konfig.Konfig;

import io.github.emuggie.konfig.KonfigLoader;

@Konfig.Configuration
public class FixtureSpec {

    public KonfigLoader<FixtureConfig> fixtureConfig() {
        KonfigLoader.Builder<FixtureConfig> builder = Konfig.builder(FixtureConfig.class)
                .template("fixture.yaml");
        builder.yaml.string("value: fixture");
        return builder.build();
    }

    public record FixtureConfig(String value) {
    }
}
