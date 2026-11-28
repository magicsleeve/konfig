package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import io.github.emuggie.konfig.fixture.FixtureSpec;
import io.github.emuggie.konfig.fixture.FixtureSpec.FixtureConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KonfigApiTest {

    @BeforeEach
    void clearRegistry() {
        Konfig.clearRegistry();
    }

    @Test
    void registersSpecOnFirstAccessAndReusesTheDefinition() throws Exception {
        Konfig.ValueObject<FixtureConfig> first =
                Konfig.valueObject(FixtureSpec.class, "fixtureConfig", FixtureConfig.class);

        assertEquals(new FixtureConfig("fixture"), first.build());
        assertSame(first, Konfig.valueObject(FixtureSpec.class, "fixtureConfig", FixtureConfig.class));
    }

    @Test
    void explicitRegistrationIsIdempotent() throws Exception {
        Konfig.register(FixtureSpec.class, FixtureSpec.class);
        Konfig.ValueObject<FixtureConfig> valueObject =
                Konfig.valueObject(FixtureSpec.class, "fixtureConfig", FixtureConfig.class);

        assertEquals(new FixtureConfig("fixture"), valueObject.build());
    }

    @Test
    void sameTargetTypeMayBeUsedBySeveralMethods() throws Exception {
        assertEquals(new SharedConfig("first"),
                Konfig.valueObject(SharedSpec.class, "first", SharedConfig.class).build());
        assertEquals(new SharedConfig("second"),
                Konfig.valueObject(SharedSpec.class, "second", SharedConfig.class).build());
    }

    @Test
    void rejectsUnknownMethodAndMismatchedTargetType() {
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class,
                () -> Konfig.valueObject(SharedSpec.class, "missing", SharedConfig.class));
        assertTrue(unknown.getMessage().contains("missing"));
        assertThrows(IllegalArgumentException.class,
                () -> Konfig.valueObject(SharedSpec.class, "first", FixtureConfig.class));
    }

    @Test
    void rejectsClassesWithoutConfigurationAnnotation() {
        assertThrows(IllegalArgumentException.class, () -> Konfig.register(NotASpec.class));
    }

    @Test
    void verifiesTemplateCompatibilityWhenRegistering() {
        assertThrows(KonfigCompatibilityException.class, () -> Konfig.register(IncompatibleSpec.class));
        assertThrows(KonfigCompatibilityException.class,
                () -> Konfig.valueObject(IncompatibleSpec.class, "incompatible", SharedConfig.class));
    }

    @Test
    void rejectsMissingGeneratedTargetWhenRegistering() {
        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> Konfig.register(MissingTargetSpec.class));
        assertTrue(exception.getMessage().contains("DoesNotExist"));
    }

    @Konfig.Configuration
    static class SharedSpec {

        Konfig.ValueObject<SharedConfig> first() {
            return Konfig.ValueObject.builder(SharedConfig.class)
                    .configure(builder -> builder.yaml.string("value: first"))
                    .build();
        }

        Konfig.ValueObject<SharedConfig> second() {
            return Konfig.ValueObject.builder(SharedConfig.class)
                    .configure(builder -> builder.yaml.string("value: second"))
                    .build();
        }
    }

    static class NotASpec {

        Konfig.ValueObject<SharedConfig> config() {
            return Konfig.ValueObject.builder(SharedConfig.class).build();
        }
    }

    @Konfig.Configuration
    static class IncompatibleSpec {

        Konfig.ValueObject<SharedConfig> incompatible() {
            return Konfig.ValueObject.builder(SharedConfig.class)
                    .template("templates/bad.yaml")
                    .build();
        }
    }

    @Konfig.Configuration
    static class MissingTargetSpec {

        Konfig.ValueObject<?> missing() {
            return Konfig.ValueObject.builder().className("DoesNotExist").build();
        }
    }

    record SharedConfig(String value) {
    }
}
