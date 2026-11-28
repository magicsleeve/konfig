package io.github.emuggie.konfig;

import io.github.emuggie.konfig.konfig.MethodNamedConfig;
import io.github.emuggie.konfig.converter.CamelCasePropertyNameConverter;
import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import io.github.emuggie.konfig.schema.TemplateCollection;
import io.github.emuggie.konfig.schema.TemplateObject;
import io.github.emuggie.konfig.schema.TemplateScalar;
import io.github.emuggie.konfig.schema.TemplateScalarType;
import io.github.emuggie.konfig.schema.TemplateSchema;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.constraints.NotBlank;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KonfigSpecsTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsExplicitGenericSpecAfterTemplateCompatibilityCheck() throws Exception {
        Path runtimeConfig = tempDir.resolve("runtime.yaml");
        Files.writeString(runtimeConfig, """
                service-name: production-api
                created-at: "2026-11-28T01:02:03"
                release-date: "2026-11-28"
                daily-time: "09:30:00"
                timestamp: "2026-11-28T01:02:03Z"
                server:
                  host: api.internal
                  port: 9090
                  tls: true
                endpoints:
                  - name: primary
                    weight: 100
                """);

        ExplicitSpec spec = new ExplicitSpec(
                List.of("templates/explicit/base.yaml", "templates/explicit/extra.yaml"), runtimeConfig);
        List<KonfigSpecs.Entry> entries = KonfigSpecs.inspect(spec);

        assertEquals(1, entries.size());
        assertEquals(AppConfig.class, entries.getFirst().declaredType());

        AppConfig loaded = KonfigSpecs.load(spec, "appConfig", AppConfig.class);
        assertEquals("production-api", loaded.serviceName());
        assertEquals(LocalDateTime.of(2026, 11, 28, 1, 2, 3), loaded.createdAt());
        assertEquals(LocalDate.of(2026, 11, 28), loaded.releaseDate());
        assertEquals(LocalTime.of(9, 30, 0), loaded.dailyTime());
        assertEquals(Instant.parse("2026-11-28T01:02:03Z"), loaded.timestamp());
        assertEquals(new Server("api.internal", 9090, true), loaded.server());
        assertEquals(List.of(new Endpoint("primary", 100)), loaded.endpoints());
    }

    @Test
    void loadsValuesFromChainedConfigurationsInOrder() throws Exception {
        Path runtimeJson = tempDir.resolve("runtime.json");
        Files.writeString(runtimeJson, """
                {
                  "createdAt": "2026-11-28T12:00:00"
                }
                """);

        Konfig.ValueObject<StringDateConfig> data = Konfig.ValueObject.builder(StringDateConfig.class)
                .template("templates/string-date.json")
                .configure(b -> b.json.string("""
                        {
                          "createdAt": "2026-11-27T00:00:00"
                        }
                        """))
                .configure(b -> b.json.file(runtimeJson))
                .build();

        StringDateConfig loaded = data.load();
        assertEquals("2026-11-28T12:00:00", loaded.createdAt());
    }

    @Test
    void rejectsIncompatibleExplicitClassAgainstTemplate() throws Exception {
        Konfig.ValueObject<MismatchedConfig> data = Konfig.ValueObject.builder(MismatchedConfig.class)
                .template("templates/bad.yaml")
                .configure(b -> b.yaml.string("server:\n  host: localhost\n  port: 8080"))
                .build();

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class, data::load);
        assertTrue(exception.mismatches().stream().anyMatch(m -> m.contains("server.port")));
        assertTrue(exception.mismatches().stream().anyMatch(m -> m.contains("missingField")));
    }

    @Test
    void resolvesClassByPackageAndNameForWildcardObjectMapAndRawReturnTypes() throws Exception {
        Path runtimeYaml = tempDir.resolve("lookup.yaml");
        Files.writeString(runtimeYaml, "value: from-lookup");

        LookupSpec spec = new LookupSpec(runtimeYaml);
        List<KonfigSpecs.Entry> entries = KonfigSpecs.inspect(spec);
        assertEquals(5, entries.size());
        for (KonfigSpecs.Entry entry : entries) {
            assertNull(entry.declaredType());
        }

        MethodNamedConfig byDefaultMethodName =
                KonfigSpecs.load(spec, "methodNamedConfig", MethodNamedConfig.class);
        assertEquals("from-lookup", byDefaultMethodName.value());

        GeneratedTargetConfig byMethodName =
                KonfigSpecs.load(spec, "generatedTargetConfig", GeneratedTargetConfig.class);
        assertEquals("from-lookup", byMethodName.value());

        LookupTargetConfig byWildcardAndExplicitName =
                KonfigSpecs.load(spec, "wildcardWithCustomName", LookupTargetConfig.class);
        assertEquals("from-lookup", byWildcardAndExplicitName.value());

        LookupTargetConfig byObject = KonfigSpecs.load(spec, "objectGeneric", LookupTargetConfig.class);
        assertEquals("from-lookup", byObject.value());

        LookupTargetConfig byMap = KonfigSpecs.load(spec, "mapGeneric", LookupTargetConfig.class);
        assertEquals("from-lookup", byMap.value());
    }

    @Test
    void resolvesGeneratedClassPackageFromConfigurationBasePackage() throws Exception {
        List<KonfigSpecs.Entry> entries = KonfigSpecs.inspect(BasePackageSpec.class);
        Map<String, String> targetClassNames = new java.util.LinkedHashMap<>();
        entries.forEach(entry -> targetClassNames.put(entry.method().getName(), entry.targetClassName()));

        assertEquals("com.example.models.ClassLevel", targetClassNames.get("classLevel"));
        assertEquals("com.example.override.MethodLevel", targetClassNames.get("methodLevel"));
        assertEquals("io.github.emuggie.konfig.konfig.DefaultPackage",
                KonfigSpecs.inspect(DefaultPackageSpec.class).getFirst().targetClassName());
    }

    @Test
    void parsesPropertiesAndXmlTemplatesIntoSchema() throws Exception {
        Konfig.ValueObject<?> data = Konfig.ValueObject.builder()
                .template("templates/schema/app.properties")
                .template("templates/schema/extra.xml")
                .configure(b -> b.property.delimiter("/"))
                .build();

        TemplateSchema schema = data.loadTemplateSchema();
        TemplateObject server = (TemplateObject) schema.root().fields().get("server");
        assertEquals(TemplateScalarType.INT, ((TemplateScalar) server.fields().get("port")).type());
        assertEquals(TemplateScalarType.BOOLEAN, ((TemplateScalar) server.fields().get("enabled")).type());

        TemplateCollection servers = (TemplateCollection) schema.root().fields().get("servers");
        TemplateObject serverItem = (TemplateObject) servers.element();
        assertEquals(TemplateScalarType.STRING, ((TemplateScalar) serverItem.fields().get("name")).type());

        TemplateScalar createdAt = (TemplateScalar) schema.root().fields().get("createdAt");
        assertEquals(TemplateScalarType.DATE_TIME, createdAt.type());
    }

    @Test
    void storesNormalizedClasspathTemplatePathsInValueObject() {
        Konfig.ValueObject.Builder<?> builder = Konfig.ValueObject.builder();
        builder.template("templates/first.yaml").template("/templates/second.yaml");
        Konfig.ValueObject<?> valueObject = builder.build();

        assertEquals(List.of("templates/first.yaml", "templates/second.yaml"), valueObject.templatePaths());
    }

    @Test
    void copiesNamedValueObjectAndLoadsConfiguredFileBeforeValidation() throws Exception {
        Path overrideFile = tempDir.resolve("override.yaml");
        Files.writeString(overrideFile, "konfigOfCopyValue: override\n");
        assertEquals("original", copyConfig().build().konfigOfCopyValue());

        CopyConfig copied = copyConfig().file(overrideFile).env().build();
        assertEquals("override", copied.konfigOfCopyValue());
        assertEquals("original", copyConfig().build().konfigOfCopyValue());
    }

    @Test
    void validatesConfiguredCopyBeforeReturningIt() throws Exception {
        Path invalidFile = tempDir.resolve("invalid.yaml");
        Files.writeString(invalidFile, "konfigOfCopyValue: \" \"\n");
        assertThrows(
                ConstraintViolationException.class,
                () -> copyConfig().file(invalidFile).build());
    }

    @Test
    void loadsConfigurationFromClasspathResource() throws Exception {
        Konfig.ValueObject<ResourceConfig> resourceConfig =
                Konfig.valueObject(ResourceSpec.class, "resourceConfig", ResourceConfig.class);
        assertEquals("from-xml", resourceConfig.build().server().host());
        assertEquals("from-xml", resourceConfig.resource("/config/xml/nested.xml").build().server().host());
        assertThrows(
                java.io.IOException.class,
                () -> resourceConfig.resource("missing-resource.xml").build());
    }

    @Test
    void parsesDotEnvTemplatesAsDirectEnvironmentVariablePaths() throws Exception {
        Konfig.ValueObject.Builder<?> builder = Konfig.ValueObject.builder();
        builder.template("templates/application.env");
        TemplateSchema schema = builder.build().loadTemplateSchema();

        TemplateObject server = (TemplateObject) schema.root().fields().get("server");
        assertEquals(TemplateScalarType.STRING, ((TemplateScalar) server.fields().get("host")).type());
        assertEquals(TemplateScalarType.INT, ((TemplateScalar) server.fields().get("port")).type());

        TemplateObject app = (TemplateObject) schema.root().fields().get("app");
        TemplateObject appServer = (TemplateObject) app.fields().get("server");
        assertEquals(TemplateScalarType.STRING, ((TemplateScalar) appServer.fields().get("region")).type());
    }

    private static Konfig.ValueObject<CopyConfig> copyConfig() throws Exception {
        return Konfig.valueObject(CopySpec.class, "copyConfig", CopyConfig.class);
    }

    @Konfig.Configuration
    static class ExplicitSpec {

        private final List<String> templatePaths;
        private final Path runtimeConfig;

        ExplicitSpec(List<String> templatePaths, Path runtimeConfig) {
            this.templatePaths = templatePaths;
            this.runtimeConfig = runtimeConfig;
        }

        Konfig.ValueObject<AppConfig> appConfig() {
            Konfig.ValueObject.Builder<AppConfig> builder =
                    Konfig.ValueObject.builder(AppConfig.class);
            templatePaths.forEach(builder::template);
            builder.yaml.converter(CamelCasePropertyNameConverter.INSTANCE).file(runtimeConfig);
            return builder.build();
        }
    }

    @Konfig.Configuration(basePackage = "com.example.models")
    static class BasePackageSpec {

        Konfig.ValueObject<?> classLevel() {
            return Konfig.ValueObject.builder().template("templates/lookup.yaml").build();
        }

        @Konfig.Configuration(basePackage = "com.example.override")
        Konfig.ValueObject<?> methodLevel() {
            return Konfig.ValueObject.builder().template("templates/lookup.yaml").build();
        }
    }

    @Konfig.Configuration
    static class DefaultPackageSpec {

        Konfig.ValueObject<?> defaultPackage() {
            return Konfig.ValueObject.builder().template("templates/lookup.yaml").build();
        }
    }

    @Konfig.Configuration
    static class LookupSpec {

        private final Path runtimeYaml;

        LookupSpec(Path runtimeYaml) {
            this.runtimeYaml = runtimeYaml;
        }

        Konfig.ValueObject<?> methodNamedConfig() {
            return Konfig.ValueObject.builder()
                    .template("templates/lookup.yaml")
                    .configure(b -> b.yaml.file(runtimeYaml))
                    .build();
        }

        @Konfig.Configuration(basePackage = "io.github.emuggie.konfig")
        Konfig.ValueObject<?> generatedTargetConfig() {
            return Konfig.ValueObject.builder()
                    .template("templates/lookup.yaml")
                    .className("KonfigSpecsTest$GeneratedTargetConfig")
                    .configure(b -> b.yaml.file(runtimeYaml))
                    .build();
        }

        @SuppressWarnings("rawtypes")
        @Konfig.Configuration(basePackage = "io.github.emuggie.konfig")
        Konfig.ValueObject wildcardWithCustomName() {
            return Konfig.ValueObject.builder()
                    .template("templates/lookup.yaml")
                    .className("KonfigSpecsTest$LookupTargetConfig")
                    .configure(b -> b.yaml.file(runtimeYaml))
                    .build();
        }

        @Konfig.Configuration(basePackage = "io.github.emuggie.konfig")
        Konfig.ValueObject<Object> objectGeneric() {
            return Konfig.ValueObject.builder(Object.class)
                    .template("templates/lookup.yaml")
                    .className("KonfigSpecsTest$LookupTargetConfig")
                    .configure(b -> b.yaml.file(runtimeYaml))
                    .build();
        }

        @Konfig.Configuration(basePackage = "io.github.emuggie.konfig")
        Konfig.ValueObject<Map<String, Object>> mapGeneric() {
            return Konfig.ValueObject.<Map<String, Object>>builder()
                    .template("templates/lookup.yaml")
                    .className("KonfigSpecsTest$LookupTargetConfig")
                    .configure(b -> b.yaml.file(runtimeYaml))
                    .build();
        }
    }

    @Konfig.Configuration
    static class CopySpec {

        Konfig.ValueObject<CopyConfig> copyConfig() {
            return Konfig.ValueObject.builder(CopyConfig.class)
                    .template("templates/copy.yaml")
                    .configure(builder -> builder.yaml.string("konfigOfCopyValue: original"))
                    .build();
        }
    }

    @Konfig.Configuration
    static class ResourceSpec {

        Konfig.ValueObject<ResourceConfig> resourceConfig() {
            return Konfig.ValueObject.builder(ResourceConfig.class)
                    .resource("config/xml/nested.xml")
                    .build();
        }
    }

    record AppConfig(
            String serviceName,
            LocalDateTime createdAt,
            LocalDate releaseDate,
            LocalTime dailyTime,
            Instant timestamp,
            Server server,
            List<Endpoint> endpoints) {
    }

    record Server(String host, int port, boolean tls) {
    }

    record Endpoint(String name, int weight) {
    }

    record StringDateConfig(String createdAt) {
    }

    record MismatchedConfig(BadServer server) {
    }

    record BadServer(String host, boolean port) {
    }

    record CopyConfig(@NotBlank String konfigOfCopyValue) {
    }

    record ResourceConfig(ResourceServer server) {
    }

    record ResourceServer(String host) {
    }

    record GeneratedTargetConfig(String value) {
    }

    record LookupTargetConfig(String value) {
    }
}
