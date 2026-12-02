package io.github.magicsleeve.konfig.maven;

import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import io.github.magicsleeve.konfig.KonfigGenerator;
import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.project.MavenProject;

public final class KonfigPrepareMojo extends AbstractMojo {

    private MavenProject project;
    private File specSourceDirectory;
    private File specResourceDirectory;
    private File specOutputDirectory;
    private File generatedSourceDirectory;
    private File stateDirectory;
    private String release;
    private String source;
    private String target;
    private String encoding;
    private List<String> specIncludes = new ArrayList<>();

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        try {
            List<String> classpath = project.getCompileClasspathElements();
            Path specOutput = specOutputDirectory.toPath().toAbsolutePath();
            Path outputDirectory = Path.of(project.getBuild().getOutputDirectory()).toAbsolutePath();
            Path sources = specSourceDirectory.toPath();
            Path resources = specResourceDirectory.toPath();
            Path state = stateDirectory.toPath();

            String fingerprint = fingerprint(sources, resources, classpath);
            Path fingerprintFile = state.resolve("fingerprint");
            boolean upToDate = Files.isDirectory(specOutput)
                    && Files.isRegularFile(fingerprintFile)
                    && Files.readString(fingerprintFile).equals(fingerprint);
            if (upToDate) {
                getLog().info("Konfig Specs are up to date");
            } else {
                deleteRecursively(specOutput);
                Files.createDirectories(specOutput);
                compileSpecs(sources, specOutput, classpath);
                copyTree(resources, specOutput);
                replaceCopiedOutputs(specOutput, outputDirectory, state.resolve("copied"));
                invalidateMainCompilation();
                Files.createDirectories(state);
                Files.writeString(fingerprintFile, fingerprint);
            }

            generateSources(specOutput, classpath);
        } catch (DependencyResolutionRequiredException | IOException exception) {
            throw new MojoExecutionException("Unable to prepare Konfig Specs", exception);
        }
    }

    private void generateSources(Path specOutput, List<String> classpath) throws MojoFailureException {
        Path generated = generatedSourceDirectory.toPath().toAbsolutePath();
        List<Path> generationClasspath = classpath.stream().map(Path::of).toList();
        try {
            KonfigGenerator.generate(List.of(specOutput), generationClasspath, generated);
        } catch (Exception exception) {
            String message = exception.getMessage();
            throw new MojoFailureException("Konfig generation failed: "
                    + (message == null || message.isBlank() ? exception.getClass().getName() : message), exception);
        }
        project.addCompileSourceRoot(generated.toString());
    }

    private void compileSpecs(Path sources, Path specOutput, List<String> classpath)
            throws IOException, MojoFailureException {
        List<String> includes = specIncludes == null ? List.of() : specIncludes;
        List<Path> javaFiles = listFiles(sources).stream()
                .filter(path -> path.getFileName().toString().endsWith(".java"))
                .filter(path -> includes.isEmpty() || includes.stream().anyMatch(include ->
                        FileSystems.getDefault()
                                .getPathMatcher("glob:" + include)
                                .matches(sources.relativize(path))))
                .toList();
        if (javaFiles.isEmpty()) {
            return;
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new MojoFailureException("Compiling Konfig Specs requires a JDK, but Maven is running on a JRE");
        }
        List<String> options = new ArrayList<>(List.of(
                "-d", specOutput.toString(),
                "-classpath", String.join(File.pathSeparator, classpath),
                "-sourcepath", sources.toString(),
                "-proc:none"));
        if (isSet(release)) {
            options.addAll(List.of("--release", release));
        } else {
            if (isSet(source)) {
                options.addAll(List.of("-source", source));
            }
            if (isSet(target)) {
                options.addAll(List.of("-target", target));
            }
        }
        Charset charset = isSet(encoding) ? Charset.forName(encoding) : StandardCharsets.UTF_8;
        options.addAll(List.of("-encoding", charset.name()));

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        boolean success;
        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, Locale.ROOT, charset)) {
            Iterable<? extends JavaFileObject> units = fileManager.getJavaFileObjectsFromPaths(javaFiles);
            success = compiler.getTask(null, fileManager, diagnostics, options, null, units).call();
        }
        List<String> errors = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
            String message = format(diagnostic);
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                getLog().error(message);
                errors.add(message);
            } else {
                getLog().warn(message);
            }
        }
        if (!success) {
            throw new MojoFailureException("Konfig Spec compilation failed:\n" + String.join("\n", errors));
        }
    }

    private void replaceCopiedOutputs(Path specOutput, Path outputDirectory, Path copiedList) throws IOException {
        if (Files.isRegularFile(copiedList)) {
            for (String relative : Files.readAllLines(copiedList)) {
                if (!relative.isBlank()) {
                    Files.deleteIfExists(outputDirectory.resolve(relative));
                }
            }
        }
        List<String> copied = new ArrayList<>();
        for (Path file : listFiles(specOutput)) {
            Path relative = specOutput.relativize(file);
            Path destination = outputDirectory.resolve(relative);
            Files.createDirectories(destination.getParent());
            Files.copy(file, destination, StandardCopyOption.REPLACE_EXISTING);
            copied.add(relative.toString());
        }
        Files.createDirectories(copiedList.getParent());
        try (Writer writer = Files.newBufferedWriter(copiedList)) {
            for (String relative : copied) {
                writer.write(relative);
                writer.write('\n');
            }
        }
    }

    private void invalidateMainCompilation() throws IOException {
        deleteRecursively(Path.of(project.getBuild().getDirectory(), "maven-status", "maven-compiler-plugin", "compile"));
    }

    private String fingerprint(Path sources, Path resources, List<String> classpath) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
        for (Path root : List.of(sources, resources)) {
            for (Path file : listFiles(root)) {
                digest.update(root.relativize(file).toString().getBytes(StandardCharsets.UTF_8));
                digest.update(Files.readAllBytes(file));
            }
        }
        List<String> includes = specIncludes == null ? List.of() : specIncludes;
        String settings = String.join("\n", classpath) + "\n" + release + "\n" + source + "\n" + target + "\n"
                + encoding + "\n" + String.join("\n", includes);
        digest.update(settings.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest.digest());
    }

    private static List<Path> listFiles(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(Files::isRegularFile).sorted().toList();
        }
    }

    private static void copyTree(Path from, Path to) throws IOException {
        for (Path file : listFiles(from)) {
            Path destination = to.resolve(from.relativize(file).toString());
            Files.createDirectories(destination.getParent());
            Files.copy(file, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(root)) {
            paths = walk.sorted((left, right) -> right.getNameCount() - left.getNameCount()).toList();
        }
        for (Path path : paths) {
            Files.deleteIfExists(path);
        }
    }

    private static boolean isSet(String value) {
        return value != null && !value.isBlank() && !value.startsWith("${");
    }

    private static String format(Diagnostic<? extends JavaFileObject> diagnostic) {
        String location = diagnostic.getSource() == null
                ? ""
                : diagnostic.getSource().getName() + ":" + diagnostic.getLineNumber() + ": ";
        return location + diagnostic.getMessage(Locale.ROOT);
    }
}
