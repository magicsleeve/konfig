package io.github.emuggie.konfig.fixture;

import io.github.emuggie.konfig.Konfig;

@Konfig.Configuration
public class FixtureSpec {

    public Konfig.ValueObject<FixtureConfig> fixtureConfig() {
        return Konfig.ValueObject.builder(FixtureConfig.class)
                .template("fixture.yaml")
                .configure(builder -> builder.yaml.string("value: fixture"))
                .build();
    }

    public record FixtureConfig(String value) {
    }
}
