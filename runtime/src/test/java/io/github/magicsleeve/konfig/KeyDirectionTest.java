package io.github.magicsleeve.konfig;

import io.github.magicsleeve.konfig.locator.KebabCaseLocator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyDirectionTest {

    @Test
    void derivesTemplateKeysFromFieldNames() throws Exception {
        KonfigLoader.Builder<ServiceConfig> builder = Konfig.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml.setLocator(KebabCaseLocator.INSTANCE);

        assertEquals("orders", builder.build().yaml("service-name: orders\n").build().serviceName());
    }

    @Test
    void rejectsSpellingsOtherThanTheTemplateKey() {
        KonfigLoader.Builder<ServiceConfig> builder = Konfig.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml.setLocator(KebabCaseLocator.INSTANCE);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().yaml("service_name: orders\n").build());

        assertTrue(exception.getMessage().contains("service_name"));
    }

    record ServiceConfig(String serviceName) {
    }
}
