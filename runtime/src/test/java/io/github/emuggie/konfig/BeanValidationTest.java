package io.github.emuggie.konfig;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BeanValidationTest {

    @Test
    void validatesNestedConfigurationAutomatically() throws Exception {
        Konfig.ValueObject.Builder<AppConfig> builder = Konfig.ValueObject.builder(AppConfig.class);
        builder.json.string("{\"server\":{\"host\":\" \"}}");

        ConstraintViolationException exception =
                assertThrows(ConstraintViolationException.class, () -> builder.build().load());

        assertEquals(
                "server.host",
                exception.getConstraintViolations().iterator().next().getPropertyPath().toString());
    }

    @Test
    void buildsUnconstrainedConfiguration() throws Exception {
        Konfig.ValueObject.Builder<UnconstrainedConfig> builder =
                Konfig.ValueObject.builder(UnconstrainedConfig.class);
        builder.json.string("{\"name\":\"loaded\"}");

        UnconstrainedConfig config = builder.build().load();

        assertEquals("loaded", config.name());
    }

    record AppConfig(@Valid Server server) {
    }

    record Server(@NotBlank String host) {
    }

    record UnconstrainedConfig(String name) {
    }
}
