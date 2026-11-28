package io.github.emuggie.konfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KonfigProcessorTest {

    @TempDir
    Path tempDir;

    @Test
    void compilesSpecsFirstAndGeneratesRecordsDuringProcessing() throws Exception {
        Path templates = tempDir.resolve("templates");
        Files.createDirectories(templates);
        Path template = templates.resolve("app.yaml");
        Files.writeString(template, """
                serviceName: demo
                server:
                  host: localhost
                """);
        Path extraTemplate = templates.resolve("extra.yaml");
        Files.writeString(extraTemplate, """
                server:
                  tls: true
                servers:
                  - name: primary
                """);
        Path envTemplate = templates.resolve("application.env");
        Files.writeString(envTemplate, """
                SERVER_PORT=8080
                FEATURE_ENABLED=true
                """);
        Path specSource = tempDir.resolve("spec-src/fixture/Spec.java");
        Files.createDirectories(specSource.getParent());
        Files.writeString(specSource, """
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration
                public class Spec {
                    public Konfig.ValueObject<?> appConfig() {
                        Konfig.ValueObject.Builder<?> builder = Konfig.ValueObject.builder();
                        builder.template("application.env").template("app.yaml").template("extra.yaml");
                        return builder.build();
                    }
                }
                """);

        Path specOutput = tempDir.resolve("spec-classes");
        Files.createDirectories(specOutput);
        String classpath = System.getProperty("java.class.path");
        int specResult = compile(List.of(
                "-proc:none",
                "-classpath",
                classpath,
                "-d",
                specOutput.toString(),
                specSource.toString()));
        assertEquals(0, specResult);

        Path appSource = tempDir.resolve("app-src/fixture/Application.java");
        Files.createDirectories(appSource.getParent());
        Files.writeString(appSource, """
                package fixture;
                class Application {
                    fixture.konfig.AppConfig config() throws Exception {
                        return fixture.konfig.Spec.appConfig().build();
                    }
                }
                """);
        Path appOutput = tempDir.resolve("app-classes");
        Files.createDirectories(appOutput);
        Path generatedOutput = tempDir.resolve("generated");
        Files.createDirectories(generatedOutput);
        int appResult = compile(List.of(
                "-processor",
                KonfigProcessor.class.getName(),
                "-processorpath",
                classpath,
                "-classpath",
                specOutput + File.pathSeparator + classpath,
                "-Akonfig.specs.output=" + specOutput,
                "-Akonfig.specs.classpath=" + specOutput + File.pathSeparator + templates
                        + File.pathSeparator + classpath,
                "-s",
                generatedOutput.toString(),
                "-d",
                appOutput.toString(),
                appSource.toString()));

        assertEquals(0, appResult);
        Path generatedSource = generatedOutput.resolve("fixture/konfig/AppConfig.java");
        assertTrue(Files.exists(generatedSource));
        String generated = Files.readString(generatedSource);
        assertTrue(generated.contains(
                "@io.github.emuggie.konfig.Konfig.Yaml(name = \"serviceName\", relative = false) java.lang.String serviceName"));
        assertTrue(generated.contains(
                "@io.github.emuggie.konfig.Konfig.SystemEnv(name = \"SERVER_PORT\") java.lang.Integer port"));
        assertTrue(generated.contains("java.util.List<ServersItem> servers"));
        assertTrue(generated.contains("java.lang.Integer port"));
        assertTrue(generated.contains("java.lang.Boolean enabled"));
        assertTrue(generated.contains("public record Server("));
        assertTrue(Files.exists(appOutput.resolve("fixture/Application.class")));
        String accessor = Files.readString(generatedOutput.resolve("fixture/konfig/Spec.java"));
        assertTrue(accessor.contains("Konfig.ValueObject<fixture.konfig.AppConfig> appConfig()"));
        assertTrue(accessor.contains("Konfig.valueObject(fixture.Spec.class, \"appConfig\", fixture.konfig.AppConfig.class, "
                + "SPEC.appConfig(), false)"));
    }

    @Test
    void rejectsSpecsWithoutTemplatesDuringProcessing() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration
                public class Spec {
                    public Konfig.ValueObject<?> appConfig() {
                        return Konfig.ValueObject.builder().build();
                    }
                }
                """);

        assertNotEquals(0, result.exitCode());
        assertTrue(result.output().contains("must declare at least one template"));
    }

    @Test
    void rejectsExplicitSpecsWithoutTemplatesDuringProcessing() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration
                public class Spec {
                    public Konfig.ValueObject<Config> appConfig() {
                        return Konfig.ValueObject.builder(Config.class).build();
                    }
                    public record Config(String value) {}
                }
                """);

        assertNotEquals(0, result.exitCode());
        assertTrue(result.output().contains("must declare at least one template"));
    }

    @Test
    void rejectsDuplicateTemplateKeysForGeneratedTypes() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration
                public class Spec {
                    public Konfig.ValueObject<?> appConfig() {
                        Konfig.ValueObject.Builder<?> builder = Konfig.ValueObject.builder();
                        builder.templates("templates/format/server.json", "templates/format/server.yaml");
                        return builder.build();
                    }
                }
                """);

        assertNotEquals(0, result.exitCode());
        assertTrue(result.output().contains("Key 'server.host' is declared in multiple templates"));
    }

    @Test
    void generatesRecordsInConfiguredBasePackage() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration(basePackage = "fixture.models")
                public class Spec {
                    public Konfig.ValueObject<?> appConfig() {
                        return Konfig.ValueObject.builder().template("templates/lookup.yaml").build();
                    }
                }
                """);

        assertEquals(0, result.exitCode(), result.output());
        String accessor = Files.readString(tempDir.resolve("app-classes/fixture/models/Spec.java"));
        assertTrue(accessor.contains("Konfig.ValueObject<fixture.models.AppConfig> appConfig()"));
        assertTrue(Files.exists(tempDir.resolve("app-classes/fixture/models/Spec.class")));
        assertTrue(Files.exists(tempDir.resolve("app-classes/fixture/models/AppConfig.class")));
    }

    @Test
    void keepsAccessorInClassLevelPackageWhenOnlyMethodDeclaresBasePackage() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration
                public class Spec {
                    @Konfig.Configuration(basePackage = "fixture.models")
                    public Konfig.ValueObject<?> appConfig() {
                        return Konfig.ValueObject.builder().template("templates/lookup.yaml").build();
                    }
                }
                """);

        assertEquals(0, result.exitCode(), result.output());
        assertTrue(Files.exists(tempDir.resolve("app-classes/fixture/konfig/Spec.class")));
        assertTrue(Files.exists(tempDir.resolve("app-classes/fixture/models/AppConfig.class")));
    }

    @Test
    void rejectsGeneratedTypeNameConflicts() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration
                public class Spec {
                    public Konfig.ValueObject<?> catalog() {
                        return Konfig.ValueObject.builder().template("templates/naming/catalog.yaml").build();
                    }
                }
                """);

        assertNotEquals(0, result.exitCode());
        assertTrue(result.output().contains("Generated type name 'Catalog' for template key 'catalog' conflicts"));
    }

    @Test
    void generatesStringComponentsForNullTemplateValues() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.emuggie.konfig.Konfig;
                @Konfig.Configuration
                public class Spec {
                    public Konfig.ValueObject<?> appConfig() {
                        return Konfig.ValueObject.builder().template("templates/defaults/app.yaml").build();
                    }
                }
                """);

        assertEquals(0, result.exitCode(), result.output());
        String generated = Files.readString(tempDir.resolve("app-classes/fixture/konfig/AppConfig.java"));
        assertTrue(generated.contains("java.lang.String description"));
    }

    private CompilationResult processSpec(String specSourceText) throws Exception {
        Path specSource = tempDir.resolve("spec-src/fixture/Spec.java");
        Files.createDirectories(specSource.getParent());
        Files.writeString(specSource, specSourceText);

        Path specOutput = tempDir.resolve("spec-classes");
        Files.createDirectories(specOutput);
        String classpath = System.getProperty("java.class.path");
        int specResult = compile(List.of(
                "-proc:none",
                "-classpath",
                classpath,
                "-d",
                specOutput.toString(),
                specSource.toString()));
        assertEquals(0, specResult);

        Path appSource = tempDir.resolve("app-src/fixture/Application.java");
        Files.createDirectories(appSource.getParent());
        Files.writeString(appSource, """
                package fixture;
                class Application {
                }
                """);
        Path appOutput = tempDir.resolve("app-classes");
        Files.createDirectories(appOutput);
        ByteArrayOutputStream compilerOutput = new ByteArrayOutputStream();
        int appResult = compile(List.of(
                "-processor",
                KonfigProcessor.class.getName(),
                "-processorpath",
                classpath,
                "-classpath",
                specOutput + File.pathSeparator + classpath,
                "-Akonfig.specs.output=" + specOutput,
                "-Akonfig.specs.classpath=" + specOutput + File.pathSeparator + classpath,
                "-d",
                appOutput.toString(),
                appSource.toString()), compilerOutput);

        return new CompilationResult(appResult, compilerOutput.toString(StandardCharsets.UTF_8));
    }

    private int compile(List<String> arguments) {
        return compile(arguments, null);
    }

    private int compile(List<String> arguments, ByteArrayOutputStream output) {
        var compiler = ToolProvider.getSystemJavaCompiler();
        return compiler.run(null, null, output, arguments.toArray(String[]::new));
    }

    private record CompilationResult(int exitCode, String output) {}
}
