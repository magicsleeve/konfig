package io.github.magicsleeve.konfig;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BeanValidationTest {

    @Test
    void validatesNestedConfigurationAutomatically() throws Exception {
        KonfigLoader<AppConfig> loader = Konfig.builder(AppConfig.class).build()
                .json("{\"server\":{\"host\":\" \"}}");

        ConstraintViolationException exception =
                assertThrows(ConstraintViolationException.class, loader::load);

        assertEquals(
                "server.host",
                exception.getConstraintViolations().iterator().next().getPropertyPath().toString());
    }

    @Test
    void buildsUnconstrainedConfiguration() throws Exception {
        KonfigLoader.Builder<UnconstrainedConfig> builder =
                Konfig.builder(UnconstrainedConfig.class);

        UnconstrainedConfig config = builder.build().json("{\"name\":\"loaded\"}").load();

        assertEquals("loaded", config.name());
    }

    record AppConfig(@Valid Server server) {
    }

    record Server(@NotBlank String host) {
    }

    record UnconstrainedConfig(String name) {
    }
}
