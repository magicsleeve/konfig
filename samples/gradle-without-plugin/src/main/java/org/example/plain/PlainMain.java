package org.example.plain;

import io.github.magicsleeve.konfig.Konfig;
import io.github.magicsleeve.konfig.KonfigLoader;
import io.github.magicsleeve.konfig.locator.KebabCaseLocator;
import io.github.magicsleeve.konfig.schema.KonfigCompatibilityException;

public class PlainMain {

    public static void main(String[] args) throws Exception {
        KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class)
                .templates("konfig/app.yaml", "konfig/app.toml", "konfig/app.json", "konfig/app.env");
        builder.yaml.setLocator(KebabCaseLocator.INSTANCE);
        builder.toml.setLocator(KebabCaseLocator.INSTANCE);
        KonfigLoader<AppConfig> loader = builder.build();

        AppConfig config = loader
                .file("config/production.yaml")
                .env()
                .build();

        System.out.println("server      : " + config.server());
        System.out.println("worker      : " + config.worker());
        System.out.println("database    : " + config.database());
        System.out.println("maintenance : " + config.maintenanceDate());

        try {
            loader.file("config/production.yaml").build();
        } catch (IllegalStateException exception) {
            System.out.println("required    : " + exception.getMessage());
        }

        KonfigLoader.Builder<MissingKeyConfig> broken = Konfig.builder(MissingKeyConfig.class)
                .template("konfig/app.yaml");
        broken.yaml.setLocator(KebabCaseLocator.INSTANCE);
        try {
            broken.build().build();
        } catch (KonfigCompatibilityException exception) {
            System.out.println("validation  : " + exception.getMessage());
        }
    }
}
