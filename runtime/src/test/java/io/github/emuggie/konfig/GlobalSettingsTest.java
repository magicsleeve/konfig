package io.github.emuggie.konfig;

import io.github.emuggie.konfig.locator.KebabCaseLocator;
import io.github.emuggie.konfig.locator.ExactLocator;
import io.github.emuggie.konfig.locator.YamlLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GlobalSettingsTest {

    private final YamlLocator original = Konfig.Settings.yaml.getLocator();

    @AfterEach
    void restore() {
        Konfig.Settings.yaml.setLocator(original);
    }

    @Test
    void appliesGlobalSettingsToNewBuilders() throws Exception {
        Konfig.Settings.yaml.setLocator(KebabCaseLocator.INSTANCE);
        KonfigLoader.Builder<ServiceConfig> builder = Konfig.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml.string("service-name: orders\n");

        assertEquals("orders", builder.build().build().serviceName());
    }

    @Test
    void builderSettingsOverrideGlobalSettings() {
        Konfig.Settings.yaml.setLocator(KebabCaseLocator.INSTANCE);
        KonfigLoader.Builder<ServiceConfig> builder = Konfig.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml.setLocator(ExactLocator.INSTANCE).string("service-name: orders\n");

        assertThrows(RuntimeException.class, () -> builder.build().build());
    }

    @Test
    void builtLoadersKeepTheirSettings() throws Exception {
        Konfig.Settings.yaml.setLocator(KebabCaseLocator.INSTANCE);
        KonfigLoader.Builder<ServiceConfig> builder = Konfig.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml.string("service-name: orders\n");
        KonfigLoader<ServiceConfig> loader = builder.build();

        Konfig.Settings.yaml.setLocator(ExactLocator.INSTANCE);

        assertEquals("orders", loader.build().serviceName());
    }

    record ServiceConfig(String serviceName) {
    }
}
