package io.github.magicsleeve.konfig.gradle;

import java.io.IOException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.bundling.Jar;
import org.gradle.api.tasks.compile.JavaCompile;

public final class KonfigGradlePlugin implements Plugin<Project> {

    private static final Pattern CONFIGURATION_ANNOTATION = Pattern.compile(
            "@(?:io\\.github\\.magicsleeve\\.konfig\\.)?Konfig\\.Configuration\\b");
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
        konfig.getJava().srcDir("src/konfig/java");
        var generatedDirectory = project.getLayout().getBuildDirectory().dir("generated/sources/konfig/java/main");
        var mainJavaSourceDirectories = project.files(project.provider(() -> {
            Set<File> directories = new LinkedHashSet<>(main.getJava().getSrcDirs());
            directories.remove(generatedDirectory.get().getAsFile());
            return directories;
        }));
        var mainSpecSources = mainJavaSourceDirectories.getAsFileTree()
                .matching(pattern -> pattern.include("**/*.java"))
                .filter(KonfigGradlePlugin::isConfigurationSpecSource);
        Set<String> mainJavaClassPaths = mainJavaClassPaths(main);

        project.getTasks()
                .named(konfig.getCompileTaskName("java"), JavaCompile.class)
                .configure(task -> {
                    task.setSource(task.getSource().plus(mainSpecSources));
                    task.getOptions().setSourcepath(mainJavaSourceDirectories);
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
        });

        TaskProvider<GenerateKonfigSources> generate = project.getTasks()
                .register("generateKonfigSources", GenerateKonfigSources.class, task -> {
                    task.setGroup("build");
                    task.setDescription("Generates Konfig configuration types and accessors from the Specs.");
                    task.getSpecClasses().from(konfig.getOutput().getClassesDirs());
                    task.getSpecClasspath().from(
                            konfig.getOutput(),
                            project.getConfigurations().getByName(konfig.getRuntimeClasspathConfigurationName()),
                            main.getResources().getSourceDirectories());
                    task.getOutputDirectory().set(generatedDirectory);
                });
        main.getJava().srcDir(generate.flatMap(GenerateKonfigSources::getOutputDirectory));
    }

    private static boolean isConfigurationSpecSource(File sourceFile) {
        if (!sourceFile.isFile() || !sourceFile.getName().endsWith(".java")) {
            return false;
        }
        try {
            String source = Files.readString(sourceFile.toPath());
            return CONFIGURATION_ANNOTATION.matcher(source).find()
                    || (source.contains("import io.github.magicsleeve.konfig.Konfig.Configuration;")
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
