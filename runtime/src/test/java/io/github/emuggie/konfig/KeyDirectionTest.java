package io.github.emuggie.konfig;

import io.github.emuggie.konfig.configuration.YamlConfiguration;
import io.github.emuggie.konfig.converter.CamelCasePropertyNameConverter;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyDirectionTest {

    @Test
    void derivesTemplateKeysFromFieldNames() throws Exception {
        Konfig.ValueObject.Builder<ServiceConfig> builder = Konfig.ValueObject.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml(new YamlConfiguration(CamelCasePropertyNameConverter.INSTANCE));
        builder.yaml.string("service-name: orders\n");

        assertEquals("orders", builder.build().build().serviceName());
    }

    @Test
    void rejectsSpellingsOtherThanTheTemplateKey() {
        Konfig.ValueObject.Builder<ServiceConfig> builder = Konfig.ValueObject.builder(ServiceConfig.class);
        builder.template("templates/naming/kebab.yaml");
        builder.yaml(new YamlConfiguration(CamelCasePropertyNameConverter.INSTANCE));
        builder.yaml.string("service_name: orders\n");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("service_name"));
    }

    record ServiceConfig(String serviceName) {
    }
}
