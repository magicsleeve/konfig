package io.github.magicsleeve.konfig.gradle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KonfigGradlePluginTest {

    @TempDir
    Path tempDir;

    @Test
    void compilesKonfigSourceSetAndUsesGeneratedConfigurationTypes() throws Exception {
        Path runtimeProject = findRepositoryRoot().resolve("runtime");
        Files.writeString(tempDir.resolve("settings.gradle"), """
                pluginManagement {
                    repositories {
                        gradlePluginPortal()
                        mavenCentral()
                    }
                }
                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                rootProject.name = 'fixture'
                include ':runtime'
                project(':runtime').projectDir = file('%s')
                """.formatted(escape(runtimeProject.toString())));
        Files.writeString(tempDir.resolve("build.gradle"), """
                plugins {
                    id 'java'
                    id 'application'
                    id 'io.github.magicsleeve.konfig'
                }

                dependencies {
                    implementation project(':runtime')
                }

                application {
                    mainClass = 'example.Application'
                }
                """);

        Path specSource = tempDir.resolve("src/konfig/java/example/AppSpec.java");
        Files.createDirectories(specSource.getParent());
        Files.writeString(specSource, """
                package example;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class AppSpec {
                    public KonfigLoader<?> appConfig() {
                        return Konfig.builder()
                            .template("app.yaml")
                            .build()
                            .file("src/konfig/resources/app-values.yaml");
                    }
                }
                """);
        Path template = tempDir.resolve("src/konfig/resources/app.yaml");
        Files.createDirectories(template.getParent());
        Files.writeString(template, "serviceName: String\n");
        Files.writeString(template.resolveSibling("app-values.yaml"), "serviceName: sample\n");

        Path appSource = tempDir.resolve("src/main/java/example/Application.java");
        Files.createDirectories(appSource.getParent());
        Files.writeString(appSource, """
                package example;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                class Application {
                    public static void main(String[] args) throws Exception {
                        example.konfig.AppConfig config = example.konfig.AppSpec.appConfig().build();
                        if (!"sample".equals(config.yaml().serviceName())) {
                            throw new IllegalStateException("Generated config was not loaded");
                        }
                    }
                }
                """);

        BuildResult result = GradleRunner.create()
                .withProjectDir(tempDir.toFile())
                .withPluginClasspath()
                .withArguments("run", "jar", "--stacktrace")
                .build();

        assertTrue(result.getOutput().contains("BUILD SUCCESSFUL"));
        assertTrue(Files.exists(tempDir.resolve("build/classes/java/main/example/konfig/AppConfig.class")));
        try (JarFile jar = new JarFile(tempDir.resolve("build/libs/fixture.jar").toFile())) {
            assertTrue(jar.getEntry("example/AppSpec.class") != null);
            assertTrue(jar.getEntry("app.yaml") != null);
        }
    }

    @Test
    void loadsSpecAndClasspathResourceFromDependencyJar() throws Exception {
        Path runtimeProject = findRepositoryRoot().resolve("runtime");
        Files.writeString(tempDir.resolve("settings.gradle"), """
                pluginManagement {
                    repositories {
                        gradlePluginPortal()
                        mavenCentral()
                    }
                }
                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                rootProject.name = 'library-fixture'
                include ':runtime', ':library', ':app'
                project(':runtime').projectDir = file('%s')
                """.formatted(escape(runtimeProject.toString())));
        Files.writeString(tempDir.resolve("build.gradle"), """
                plugins {
                    id 'base'
                    id 'io.github.magicsleeve.konfig' apply false
                }

                allprojects {
                    repositories {
                        mavenCentral()
                    }
                }

                project(':library') {
                    apply plugin: 'java'
                    apply plugin: 'io.github.magicsleeve.konfig'
                    dependencies {
                        implementation project(':runtime')
                    }
                }

                project(':app') {
                    apply plugin: 'java'
                    apply plugin: 'application'
                    dependencies {
                        implementation project(':runtime')
                        implementation files("${rootDir}/library/build/libs/library.jar")
                    }
                    application {
                        mainClass = 'example.Application'
                    }
                }
                """);

        Path specSource = tempDir.resolve("library/src/konfig/java/library/LibrarySpec.java");
        Files.createDirectories(specSource.getParent());
        Files.writeString(specSource, """
                package library;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class LibrarySpec {
                    public KonfigLoader<?> libraryConfig() {
                        return Konfig.builder()
                            .template("schema.xml")
                            .build()
                            .resource("a.xml");
                    }
                }
                """);
        Path resources = tempDir.resolve("library/src/konfig/resources");
        Files.createDirectories(resources);
        Files.writeString(resources.resolve("schema.xml"), "<config><value>String</value></config>");
        Files.writeString(resources.resolve("a.xml"), "<config><value>from-library</value></config>");

        Path appSource = tempDir.resolve("app/src/main/java/example/Application.java");
        Files.createDirectories(appSource.getParent());
        Files.writeString(appSource, """
                package example;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                class Application {
                    public static void main(String[] args) throws Exception {
                        String value = library.konfig.LibrarySpec.libraryConfig().build().xml().value();
                        if (!"from-library".equals(value)) {
                            throw new IllegalStateException("Dependency JAR config was not loaded");
                        }
                    }
                }
                """);

        GradleRunner.create()
                .withProjectDir(tempDir.toFile())
                .withPluginClasspath()
                .withArguments(":library:jar", "--stacktrace")
                .build();

        Path libraryJar = tempDir.resolve("library/build/libs/library.jar");
        try (JarFile jar = new JarFile(libraryJar.toFile())) {
            assertTrue(jar.getEntry("library/LibrarySpec.class") != null);
            assertTrue(jar.getEntry("a.xml") != null);
        }

        BuildResult result = GradleRunner.create()
                .withProjectDir(tempDir.toFile())
                .withPluginClasspath()
                .withArguments(":app:run", "--stacktrace")
                .build();
        assertTrue(result.getOutput().contains("BUILD SUCCESSFUL"));
    }

    @Test
    void regeneratesWhenTemplateChangesAndExposesExplicitTypesToMain() throws Exception {
        Path runtimeProject = findRepositoryRoot().resolve("runtime");
        Files.writeString(tempDir.resolve("settings.gradle"), """
                dependencyResolutionManagement {
                    repositories {
                        mavenCentral()
                    }
                }
                rootProject.name = 'incremental-fixture'
                include ':runtime'
                project(':runtime').projectDir = file('%s')
                """.formatted(escape(runtimeProject.toString())));
        Files.writeString(tempDir.resolve("build.gradle"), """
                plugins {
                    id 'java'
                    id 'io.github.magicsleeve.konfig'
                }

                dependencies {
                    implementation project(':runtime')
                }
                """);
        Path specSource = tempDir.resolve("src/konfig/java/example/AppSpec.java");
        Files.createDirectories(specSource.getParent());
        Files.writeString(specSource, """
                package example;
                import io.github.magicsleeve.konfig.Konfig;
                import io.github.magicsleeve.konfig.KonfigLoader;
                @Konfig.Configuration
                public class AppSpec {
                    public KonfigLoader<?> generated() {
                        return Konfig.builder().template("app.yaml").build();
                    }
                    public KonfigLoader<Explicit> explicit() {
                        return Konfig.builder(Explicit.class).template("explicit.yaml").build();
                    }
                    public record Explicit(String first) {}
                }
                """);
        Path template = tempDir.resolve("src/konfig/resources/app.yaml");
        Files.createDirectories(template.getParent());
        Files.writeString(template, "first: String\n");
        Files.writeString(template.resolveSibling("explicit.yaml"), "first: String\n");
        Path appSource = tempDir.resolve("src/main/java/example/Application.java");
        Files.createDirectories(appSource.getParent());
        Files.writeString(appSource, """
                package example;
                class Application {
                    AppSpec.Explicit explicit;
                    example.konfig.Generated generated;
                }
                """);

        GradleRunner runner = GradleRunner.create()
                .withProjectDir(tempDir.toFile())
                .withPluginClasspath()
                .withArguments("compileJava", "--stacktrace");
        runner.build();
        Path generated = tempDir.resolve("build/generated/sources/konfig/java/main/example/konfig/Generated.java");
        assertTrue(!Files.readString(generated).contains("second"));

        Files.writeString(template, "first: String\nsecond: String\n");
        runner.build();
        assertTrue(Files.readString(generated).contains("java.lang.String second"));
    }

    private Path findRepositoryRoot() {
        Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            if (Files.exists(current.resolve("runtime/build.gradle.kts"))
                    && Files.exists(current.resolve("settings.gradle.kts"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to find repository root");
    }

    private String escape(String path) {
        return path.replace("\\", "\\\\").replace("'", "\\'");
    }
}
