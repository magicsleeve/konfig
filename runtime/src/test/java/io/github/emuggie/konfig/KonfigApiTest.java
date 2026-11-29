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
        KonfigLoader<FixtureConfig> first =
                Konfig.getLoader(FixtureSpec.class, "fixtureConfig", FixtureConfig.class);

        assertEquals(new FixtureConfig("fixture"), first.build());
        assertSame(first, Konfig.getLoader(FixtureSpec.class, "fixtureConfig", FixtureConfig.class));
    }

    @Test
    void explicitRegistrationIsIdempotent() throws Exception {
        Konfig.register(FixtureSpec.class, FixtureSpec.class);
        KonfigLoader<FixtureConfig> loader =
                Konfig.getLoader(FixtureSpec.class, "fixtureConfig", FixtureConfig.class);

        assertEquals(new FixtureConfig("fixture"), loader.build());
    }

    @Test
    void sameTargetTypeMayBeUsedBySeveralMethods() throws Exception {
        assertEquals(new SharedConfig("first"),
                Konfig.getLoader(SharedSpec.class, "first", SharedConfig.class).build());
        assertEquals(new SharedConfig("second"),
                Konfig.getLoader(SharedSpec.class, "second", SharedConfig.class).build());
    }

    @Test
    void rejectsUnknownMethodAndMismatchedTargetType() {
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class,
                () -> Konfig.getLoader(SharedSpec.class, "missing", SharedConfig.class));
        assertTrue(unknown.getMessage().contains("missing"));
        assertThrows(IllegalArgumentException.class,
                () -> Konfig.getLoader(SharedSpec.class, "first", FixtureConfig.class));
    }

    @Test
    void rejectsClassesWithoutConfigurationAnnotation() {
        assertThrows(IllegalArgumentException.class, () -> Konfig.register(NotASpec.class));
    }

    @Test
    void verifiesTemplateCompatibilityWhenRegistering() {
        assertThrows(KonfigCompatibilityException.class, () -> Konfig.register(IncompatibleSpec.class));
        assertThrows(KonfigCompatibilityException.class,
                () -> Konfig.getLoader(IncompatibleSpec.class, "incompatible", SharedConfig.class));
    }

    @Test
    void rejectsMissingGeneratedTargetWhenRegistering() {
        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> Konfig.register(MissingTargetSpec.class));
        assertTrue(exception.getMessage().contains("DoesNotExist"));
    }

    @Konfig.Configuration
    static class SharedSpec {

        KonfigLoader<SharedConfig> first() {
            KonfigLoader.Builder<SharedConfig> builder = Konfig.builder(SharedConfig.class);
            builder.yaml.string("value: first");
            return builder.build();
        }

        KonfigLoader<SharedConfig> second() {
            KonfigLoader.Builder<SharedConfig> builder = Konfig.builder(SharedConfig.class);
            builder.yaml.string("value: second");
            return builder.build();
        }
    }

    static class NotASpec {

        KonfigLoader<SharedConfig> config() {
            return Konfig.builder(SharedConfig.class).build();
        }
    }

    @Konfig.Configuration
    static class IncompatibleSpec {

        KonfigLoader<SharedConfig> incompatible() {
            return Konfig.builder(SharedConfig.class)
                    .template("templates/bad.yaml")
                    .build();
        }
    }

    @Konfig.Configuration
    static class MissingTargetSpec {

        KonfigLoader<?> missing() {
            return Konfig.builder().className("DoesNotExist").build();
        }
    }

    record SharedConfig(String value) {
    }
}
