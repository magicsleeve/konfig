package io.github.emuggie.konfig.maven;

import java.util.Arrays;
import java.util.List;
import org.apache.maven.MavenExecutionException;
import org.apache.maven.model.Build;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KonfigLifecycleParticipantTest {

    @Test
    void leavesProjectsWithoutKonfigUntouched() throws Exception {
        MavenProject project = project(compiler());

        KonfigLifecycleParticipant.configure(project);

        assertNull(compilerOf(project).getExecutionsAsMap().get("default-compile"));
    }

    @Test
    void configuresPrepareExecutionAndMainCompilation() throws Exception {
        MavenProject project = project(konfig(), compiler());

        KonfigLifecycleParticipant.configure(project);

        PluginExecution prepare = project.getPlugin(KonfigLifecycleParticipant.PLUGIN_KEY).getExecutions().getFirst();
        assertEquals("process-resources", prepare.getPhase());
        assertEquals(List.of("prepare"), prepare.getGoals());

        Xpp3Dom configuration = mainCompileConfiguration(project);
        assertEquals(List.of(
                        "-Akonfig.specs.output=${konfig.specs.output}",
                        "-Akonfig.specs.classpath=${konfig.specs.classpath}"),
                values(configuration.getChild("compilerArgs"), "arg"));
        Xpp3Dom path = configuration.getChild("annotationProcessorPaths").getChild("path");
        assertEquals("io.github.emuggie", path.getChild("groupId").getValue());
        assertEquals("konfig-runtime", path.getChild("artifactId").getValue());
        assertEquals("1.2.3", path.getChild("version").getValue());
        assertEquals("full", configuration.getChild("proc").getValue());
    }

    @Test
    void keepsUserSettingsAndDoesNotDuplicateOnRepeatedConfiguration() throws Exception {
        Plugin compiler = compiler();
        PluginExecution mainCompile = new PluginExecution();
        mainCompile.setId("default-compile");
        Xpp3Dom configuration = new Xpp3Dom("configuration");
        Xpp3Dom compilerArgs = new Xpp3Dom("compilerArgs");
        compilerArgs.addChild(element("arg", "-Xlint"));
        configuration.addChild(compilerArgs);
        Xpp3Dom paths = new Xpp3Dom("annotationProcessorPaths");
        Xpp3Dom lombok = new Xpp3Dom("path");
        lombok.addChild(element("groupId", "org.projectlombok"));
        lombok.addChild(element("artifactId", "lombok"));
        paths.addChild(lombok);
        configuration.addChild(paths);
        configuration.addChild(element("proc", "only"));
        mainCompile.setConfiguration(configuration);
        compiler.addExecution(mainCompile);
        MavenProject project = project(konfig(), compiler);

        KonfigLifecycleParticipant.configure(project);
        KonfigLifecycleParticipant.configure(project);

        Xpp3Dom result = mainCompileConfiguration(project);
        assertEquals(3, result.getChild("compilerArgs").getChildren("arg").length);
        assertEquals("-Xlint", result.getChild("compilerArgs").getChildren("arg")[0].getValue());
        assertEquals(2, result.getChild("annotationProcessorPaths").getChildren("path").length);
        assertEquals("only", result.getChild("proc").getValue());
        assertEquals(1, project.getPlugin(KonfigLifecycleParticipant.PLUGIN_KEY).getExecutions().size());
    }

    @Test
    void requiresTheCompilerPlugin() {
        MavenProject project = project(konfig());

        assertThrows(MavenExecutionException.class, () -> KonfigLifecycleParticipant.configure(project));
    }

    private static MavenProject project(Plugin... plugins) {
        Model model = new Model();
        Build build = new Build();
        Arrays.stream(plugins).forEach(build::addPlugin);
        model.setBuild(build);
        return new MavenProject(model);
    }

    private static Plugin konfig() {
        Plugin plugin = new Plugin();
        plugin.setGroupId("io.github.emuggie");
        plugin.setArtifactId("konfig-maven-plugin");
        plugin.setVersion("1.2.3");
        return plugin;
    }

    private static Plugin compiler() {
        Plugin plugin = new Plugin();
        plugin.setGroupId("org.apache.maven.plugins");
        plugin.setArtifactId("maven-compiler-plugin");
        return plugin;
    }

    private static Plugin compilerOf(MavenProject project) {
        return project.getPlugin(KonfigLifecycleParticipant.COMPILER_PLUGIN_KEY);
    }

    private static Xpp3Dom mainCompileConfiguration(MavenProject project) {
        return (Xpp3Dom) compilerOf(project).getExecutionsAsMap().get("default-compile").getConfiguration();
    }

    private static List<String> values(Xpp3Dom parent, String name) {
        return Arrays.stream(parent.getChildren(name)).map(Xpp3Dom::getValue).toList();
    }

    private static Xpp3Dom element(String name, String value) {
        Xpp3Dom element = new Xpp3Dom(name);
        element.setValue(value);
        return element;
    }
}
