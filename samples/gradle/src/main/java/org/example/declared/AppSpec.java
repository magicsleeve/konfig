package org.example.declared;

import io.github.emuggie.konfig.Konfig;
import io.github.emuggie.konfig.KonfigLoader;
import io.github.emuggie.konfig.locator.KebabCaseLocator;

@Konfig.Configuration
public class AppSpec {

    public KonfigLoader<AppConfig> app() {
        KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class)
                .templates(
                        "konfig/declared/app.yaml",
                        "konfig/declared/app.toml",
                        "konfig/declared/app.json",
                        "konfig/declared/app.xml",
                        "konfig/declared/app.properties",
                        "konfig/declared/app.env");
        builder.yaml.setLocator(KebabCaseLocator.INSTANCE);
        builder.toml.setLocator(KebabCaseLocator.INSTANCE);
        return builder.build();
    }
}
