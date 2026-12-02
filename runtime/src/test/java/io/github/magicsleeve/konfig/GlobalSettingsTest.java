package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.locator.KebabCaseLocator;
import io.github.magicsleeve.konfig.locator.ExactLocator;
import io.github.magicsleeve.konfig.locator.YamlLocator;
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

        assertEquals("orders", builder.build().yaml("service-name: orders\n").build().serviceName());
    }

    @Test
    void builderSettingsOverrideGlobalSettings() {
        Konfig.Settings.yaml.setLocator(KebabCaseLocator.INSTANCE);
        KonfigLoader.Builder<ServiceConfig> builder = Konfig.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml.setLocator(ExactLocator.INSTANCE);

        assertThrows(RuntimeException.class, () -> builder.build().yaml("service-name: orders\n").build());
    }

    @Test
    void builtLoadersKeepTheirSettings() throws Exception {
        Konfig.Settings.yaml.setLocator(KebabCaseLocator.INSTANCE);
        KonfigLoader.Builder<ServiceConfig> builder = Konfig.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        KonfigLoader<ServiceConfig> loader = builder.build().yaml("service-name: orders\n");

        Konfig.Settings.yaml.setLocator(ExactLocator.INSTANCE);

        assertEquals("orders", loader.build().serviceName());
    }

    record ServiceConfig(String serviceName) {
    }
}
