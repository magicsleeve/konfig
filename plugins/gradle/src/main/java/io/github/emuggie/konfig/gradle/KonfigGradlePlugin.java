package io.github.emuggie.konfig.gradle;

import java.io.IOException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.bundling.Jar;
import org.gradle.api.tasks.compile.JavaCompile;

public final class KonfigGradlePlugin implements Plugin<Project> {

    private static final Pattern CONFIGURATION_ANNOTATION = Pattern.compile(
            "@(?:io\\.github\\.emuggie\\.konfig\\.)?Konfig\\.Configuration\\b");
    private static final Pattern SIMPLE_CONFIGURATION_ANNOTATION = Pattern.compile("@Configuration\\b");

    @Override
    public void apply(Project project) {
        project.getPluginManager().withPlugin("java", ignored -> configureJavaProject(project));
    }

    private void configureJavaProject(Project project) {
        SourceSetContainer sourceSets =
                project.getExtensions().getByType(SourceSetContainer.class);
        SourceSet main = sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME);
        SourceSet konfig = sourceSets.maybeCreate("konfig");
        var triggerDirectory = project.getLayout().getBuildDirectory().dir("generated/sources/konfig-trigger/java");
        TaskProvider<Task> generateTrigger =
                project.getTasks().register("generateKonfigCompileTrigger", task -> {
                    task.getOutputs().dir(triggerDirectory);
                    task.doLast(ignored -> {
                        Path source = triggerDirectory.get()
                                .file("io/github/emuggie/konfig/generated/KonfigCompileTrigger.java")
                                .getAsFile()
                                .toPath();
                        try {
                            Files.createDirectories(source.getParent());
                            Files.writeString(source, """
                                    package io.github.emuggie.konfig.generated;
                                    final class KonfigCompileTrigger {
                                    }
                                    """);
                        } catch (IOException exception) {
                            throw new GradleException("Failed to generate Konfig compile trigger", exception);
                        }
                    });
                });
        main.getJava().srcDir(triggerDirectory);
        konfig.getJava().srcDir("src/konfig/java");
        var mainSpecSources = main.getJava().filter(KonfigGradlePlugin::isConfigurationSpecSource);
        Set<String> mainJavaClassPaths = mainJavaClassPaths(main);
        Set<File> mainJavaSourceDirectories = new LinkedHashSet<>(main.getJava().getSrcDirs());
        mainJavaSourceDirectories.remove(triggerDirectory.get().getAsFile());

        project.getTasks()
                .named(konfig.getCompileTaskName("java"), JavaCompile.class)
                .configure(task -> {
                    task.setSource(task.getSource().plus(mainSpecSources));
                    task.getOptions().setSourcepath(project.files(mainJavaSourceDirectories));
                });

        project.getConfigurations()
                .named(konfig.getImplementationConfigurationName())
                .configure(configuration -> configuration.extendsFrom(
                        project.getConfigurations().getByName(main.getImplementationConfigurationName())));
        project.getConfigurations()
                .named(konfig.getCompileOnlyConfigurationName())
                .configure(configuration -> configuration.extendsFrom(
                        project.getConfigurations().getByName(main.getCompileOnlyConfigurationName())));
        project.getConfigurations()
                .named(konfig.getRuntimeOnlyConfigurationName())
                .configure(configuration -> configuration.extendsFrom(
                        project.getConfigurations().getByName(main.getRuntimeOnlyConfigurationName())));
        konfig.setCompileClasspath(konfig.getCompileClasspath().plus(main.getCompileClasspath()));
        konfig.setRuntimeClasspath(
                konfig.getRuntimeClasspath()
                        .plus(main.getRuntimeClasspath().minus(main.getOutput()))
                        .plus(main.getResources().getSourceDirectories()));
        main.setCompileClasspath(main.getCompileClasspath().plus(konfig.getOutput()));
        main.setRuntimeClasspath(main.getRuntimeClasspath().plus(konfig.getOutput()));
        project.getTasks().named("jar", Jar.class).configure(task -> {
            task.from(konfig.getOutput(), copySpec -> copySpec.eachFile(details -> {
                if (isMainSpecOutput(details.getPath(), mainJavaClassPaths)) {
                    details.exclude();
                }
            }));
            task.exclude("io/github/emuggie/konfig/generated/KonfigCompileTrigger.class");
        });

        Project runtimeProject = project.getRootProject().findProject(":runtime");
        String pluginVersion = KonfigGradlePlugin.class.getPackage().getImplementationVersion();
        if (runtimeProject == null && (pluginVersion == null || pluginVersion.isBlank())) {
            throw new IllegalStateException("The Konfig plugin artifact does not declare its version");
        }
        Dependency processorDependency = runtimeProject == null
                ? project.getDependencies().create("io.github.emuggie:konfig-runtime:" + pluginVersion)
                : project.getDependencies().project(Map.of("path", runtimeProject.getPath()));
        project.getDependencies().add(main.getAnnotationProcessorConfigurationName(), processorDependency);

        project.getTasks()
                .named(main.getCompileTaskName("java"), JavaCompile.class)
                .configure(task -> {
                    task.dependsOn(generateTrigger);
                    task.getInputs().files(konfig.getOutput()).withPropertyName("konfigOutput");
                    task.getOptions()
                            .getCompilerArgs()
                            .add("-Akonfig.specs.output="
                                    + konfig.getOutput().getClassesDirs().getSingleFile().getAbsolutePath());
                    task.getOptions()
                            .getCompilerArgs()
                            .add("-Akonfig.specs.classpath=" + konfig.getRuntimeClasspath().getAsPath());
                });
    }

    private static boolean isConfigurationSpecSource(File sourceFile) {
        if (!sourceFile.isFile() || !sourceFile.getName().endsWith(".java")) {
            return false;
        }
        try {
            String source = Files.readString(sourceFile.toPath());
            return CONFIGURATION_ANNOTATION.matcher(source).find()
                    || (source.contains("import io.github.emuggie.konfig.Konfig.Configuration;")
                            && SIMPLE_CONFIGURATION_ANNOTATION.matcher(source).find());
        } catch (IOException exception) {
            throw new GradleException("Failed to inspect Konfig source " + sourceFile, exception);
        }
    }

    private static Set<String> mainJavaClassPaths(SourceSet main) {
        Set<String> classPaths = new LinkedHashSet<>();
        for (File sourceRoot : main.getJava().getSrcDirs()) {
            if (!sourceRoot.isDirectory()) {
                continue;
            }
            var sourceFiles = sourceRoot.toPath().getFileSystem();
            try (var paths = Files.walk(sourceRoot.toPath())) {
                paths.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".java"))
                        .map(sourceRoot.toPath()::relativize)
                        .map(Path::toString)
                        .map(path -> path.replace(sourceFiles.getSeparator(), "/")
                                .replaceFirst("\\.java$", ".class"))
                        .forEach(classPaths::add);
            } catch (IOException exception) {
                throw new GradleException("Failed to inspect main Java sources under " + sourceRoot, exception);
            }
        }
        return classPaths;
    }

    private static boolean isMainSpecOutput(String path, Set<String> mainSpecClassPaths) {
        for (String classPath : mainSpecClassPaths) {
            String nestedClassPrefix = classPath.substring(0, classPath.length() - ".class".length()) + "$";
            if (path.equals(classPath) || path.startsWith(nestedClassPrefix)) {
                return true;
            }
        }
        return false;
    }
}
