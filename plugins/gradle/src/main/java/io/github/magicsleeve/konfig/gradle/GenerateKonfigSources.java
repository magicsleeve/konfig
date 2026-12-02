package io.github.magicsleeve.konfig.gradle;

import io.github.magicsleeve.konfig.KonfigGenerator;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;

@CacheableTask
public abstract class GenerateKonfigSources extends DefaultTask {

    @Classpath
    public abstract ConfigurableFileCollection getSpecClasses();

    @Classpath
    public abstract ConfigurableFileCollection getSpecClasspath();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDirectory();

    @TaskAction
    public void generate() {
        Path output = getOutputDirectory().get().getAsFile().toPath();
        List<Path> classpath = getSpecClasspath().getFiles().stream().map(File::toPath).toList();
        List<Path> specClasses = getSpecClasses().getFiles().stream().map(File::toPath).toList();
        try {
            KonfigGenerator.generate(specClasses, classpath, output);
        } catch (Exception exception) {
            String message = exception.getMessage();
            throw new GradleException("Konfig generation failed: "
                    + (message == null || message.isBlank() ? exception.getClass().getName() : message), exception);
        }
    }
}
