package io.github.magicsleeve.konfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KonfigGeneratorTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesRecordsAndAccessorsFromCompiledSpecs() throws Exception {
        Path templates = tempDir.resolve("templates");
        Files.createDirectories(templates);
        Path template = templates.resolve("app.yaml");
        Files.writeString(template, """
                serviceName: String
                server:
                  host: String
                """);
        Path extraTemplate = templates.resolve("extra.yaml");
        Files.writeString(extraTemplate, """
                server:
                  tls: boolean
                servers:
                  - name: String
                """);
        Path envTemplate = templates.resolve("application.env");
        Files.writeString(envTemplate, """
                SERVER_PORT=int
                FEATURE_ENABLED=Boolean
                """);
        Path specSource = tempDir.resolve("spec-src/fixture/Spec.java");
        Files.createDirectories(specSource.getParent());
        Files.writeString(specSource, """
                package fixture;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class Spec {
                    public KonfigLoader<?> appConfig() {
                        KonfigLoader.Builder<?> builder = Konfig.builder();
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
                    String host() throws Exception {
                        return config().yaml().server().host();
                    }
                }
                """);
        Path appOutput = tempDir.resolve("app-classes");
        Files.createDirectories(appOutput);
        Path generatedOutput = tempDir.resolve("generated");
        KonfigGenerator.generate(List.of(specOutput), classpathOf(templates), generatedOutput);
        int appResult = compileApplication(specOutput, classpath, appOutput, appSource, generatedOutput, null);

        assertEquals(0, appResult);
        Path generatedSource = generatedOutput.resolve("fixture/konfig/AppConfig.java");
        assertTrue(Files.exists(generatedSource));
        String generated = Files.readString(generatedSource);
        assertTrue(generated.contains(
                "@io.github.magicsleeve.konfig.Konfig.Yaml(name = \"serviceName\", relative = false) java.lang.String serviceName"));
        assertTrue(generated.contains("public record AppConfig(Yaml yaml, Env env)"), generated);
        assertTrue(generated.contains(
                "@io.github.magicsleeve.konfig.Konfig.SystemEnv(name = \"SERVER_PORT\") int serverPort"), generated);
        assertTrue(generated.contains(
                "@io.github.magicsleeve.konfig.Konfig.SystemEnv(name = \"FEATURE_ENABLED\") java.lang.Boolean featureEnabled"));
        assertTrue(generated.contains("java.util.List<ServersItem> servers"));
        assertTrue(generated.contains("@io.github.magicsleeve.konfig.Konfig.Yaml(name = \"server.tls\", relative = false) boolean tls"));
        assertTrue(generated.contains("public record Server("));
        assertTrue(Files.exists(appOutput.resolve("fixture/Application.class")));
        String accessor = Files.readString(generatedOutput.resolve("fixture/konfig/Spec.java"));
        assertTrue(accessor.contains("KonfigLoader<fixture.konfig.AppConfig> appConfig()"));
        assertTrue(accessor.contains("Konfig.getLoader(fixture.Spec.class, \"appConfig\", fixture.konfig.AppConfig.class, "
                + "SPEC.appConfig(), false)"));
    }

    @Test
    void returnsMapsGroupedByFormatWithTemplateKeys() throws Exception {
        Path templates = tempDir.resolve("templates");
        Files.createDirectories(templates);
        Files.writeString(templates.resolve("map.yaml"), "server:\n  host-name: String\n");
        Files.writeString(templates.resolve("map.toml"), "[server]\nport = \"int\"\n");
        Files.writeString(templates.resolve("values.yaml"), "server:\n  host-name: localhost\n");
        Files.writeString(templates.resolve("values.toml"), "[server]\nport = 8080\n");
        Path specSource = tempDir.resolve("spec-src/fixture/Spec.java");
        Files.createDirectories(specSource.getParent());
        Files.writeString(specSource, """
                package fixture;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                import java.util.Map;
                @Konfig.Configuration
                public class Spec {
                    public KonfigLoader<Map<String, Object>> serverMap() {
                        return Konfig.<Map<String, Object>>builder()
                                .templates("map.yaml", "map.toml")
                                .build();
                    }
                }
                """);
        Path specOutput = tempDir.resolve("spec-classes");
        Files.createDirectories(specOutput);
        String classpath = System.getProperty("java.class.path");
        assertEquals(0, compile(List.of("-proc:none", "-classpath", classpath, "-d", specOutput.toString(),
                specSource.toString())));
        Path appSource = tempDir.resolve("app-src/fixture/Application.java");
        Files.createDirectories(appSource.getParent());
        Files.writeString(appSource, """
                package fixture;
                public class Application {
                    public static Object load() throws Exception {
                        return fixture.konfig.Spec.serverMap()
                                .resource("values.yaml")
                                .resource("values.toml")
                                .build();
                    }
                }
                """);
        Path appOutput = tempDir.resolve("app-classes");
        Files.createDirectories(appOutput);
        Path generatedOutput = tempDir.resolve("generated");
        KonfigGenerator.generate(List.of(specOutput), classpathOf(templates), generatedOutput);
        assertEquals(0, compileApplication(specOutput, classpath, appOutput, appSource, generatedOutput, null));

        try (var loader = new java.net.URLClassLoader(new java.net.URL[] {
                appOutput.toUri().toURL(), specOutput.toUri().toURL(), templates.toUri().toURL()},
                getClass().getClassLoader())) {
            Thread thread = Thread.currentThread();
            ClassLoader previous = thread.getContextClassLoader();
            thread.setContextClassLoader(loader);
            try {
                Object map = loader.loadClass("fixture.Application").getMethod("load").invoke(null);
                assertEquals(java.util.Map.of(
                        "yaml", java.util.Map.of("server", java.util.Map.of("host-name", "localhost")),
                        "toml", java.util.Map.of("server", java.util.Map.of("port", 8080))), map);
            } finally {
                thread.setContextClassLoader(previous);
            }
        }
    }

    @Test
    void rejectsSpecsWithoutTemplatesDuringGeneration() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class Spec {
                    public KonfigLoader<?> appConfig() {
                        return Konfig.builder().build();
                    }
                }
                """);

        assertNotEquals(0, result.exitCode());
        assertTrue(result.output().contains("must declare at least one template"));
    }

    @Test
    void rejectsExplicitSpecsWithoutTemplatesDuringGeneration() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class Spec {
                    public KonfigLoader<Config> appConfig() {
                        return Konfig.builder(Config.class).build();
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
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class Spec {
                    public KonfigLoader<?> appConfig() {
                        KonfigLoader.Builder<?> builder = Konfig.builder();
                        builder.templates("templates/format/server.json", "templates/format/server.yaml");
                        return builder.build();
                    }
                }
                """);

        assertNotEquals(0, result.exitCode());
        assertTrue(result.output().contains("Template key 'server.host' is declared by both JSON"), result.output());
    }

    @Test
    void generatesRecordsInConfiguredBasePackage() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration(basePackage = "fixture.models")
                public class Spec {
                    public KonfigLoader<?> appConfig() {
                        return Konfig.builder().template("templates/lookup.yaml").build();
                    }
                }
                """);

        assertEquals(0, result.exitCode(), result.output());
        String accessor = Files.readString(tempDir.resolve("generated/fixture/models/Spec.java"));
        assertTrue(accessor.contains("KonfigLoader<fixture.models.AppConfig> appConfig()"));
        assertTrue(Files.exists(tempDir.resolve("app-classes/fixture/models/Spec.class")));
        assertTrue(Files.exists(tempDir.resolve("app-classes/fixture/models/AppConfig.class")));
    }

    @Test
    void keepsAccessorInClassLevelPackageWhenOnlyMethodDeclaresBasePackage() throws Exception {
        CompilationResult result = processSpec("""
                package fixture;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class Spec {
                    @Konfig.Configuration(basePackage = "fixture.models")
                    public KonfigLoader<?> appConfig() {
                        return Konfig.builder().template("templates/lookup.yaml").build();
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
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class Spec {
                    public KonfigLoader<?> catalog() {
                        return Konfig.builder().template("templates/naming/catalog.yaml").build();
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
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class Spec {
                    public KonfigLoader<?> appConfig() {
                        return Konfig.builder().template("templates/defaults/app.yaml").build();
                    }
                }
                """);

        assertEquals(0, result.exitCode(), result.output());
        String generated = Files.readString(tempDir.resolve("generated/fixture/konfig/AppConfig.java"));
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
        Path generatedOutput = tempDir.resolve("generated");
        try {
            KonfigGenerator.generate(List.of(specOutput), classpathOf(), generatedOutput);
        } catch (IOException | ReflectiveOperationException | RuntimeException exception) {
            return new CompilationResult(1, String.valueOf(exception.getMessage()));
        }
        ByteArrayOutputStream compilerOutput = new ByteArrayOutputStream();
        int appResult = compileApplication(specOutput, classpath, appOutput, appSource, generatedOutput, compilerOutput);
        return new CompilationResult(appResult, compilerOutput.toString(StandardCharsets.UTF_8));
    }

    private int compileApplication(
            Path specOutput,
            String classpath,
            Path appOutput,
            Path appSource,
            Path generatedOutput,
            ByteArrayOutputStream output) throws IOException {
        List<String> arguments = new ArrayList<>(List.of(
                "-proc:none",
                "-classpath",
                specOutput + File.pathSeparator + classpath,
                "-d",
                appOutput.toString(),
                appSource.toString()));
        if (Files.isDirectory(generatedOutput)) {
            try (var generated = Files.walk(generatedOutput)) {
                generated.filter(path -> path.toString().endsWith(".java")).map(Path::toString).forEach(arguments::add);
            }
        }
        return compile(arguments, output);
    }

    private static List<Path> classpathOf(Path... extra) {
        List<Path> entries = new ArrayList<>(List.of(extra));
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            entries.add(Path.of(entry));
        }
        return entries;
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
