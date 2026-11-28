package io.github.emuggie.konfig.maven;

import javax.inject.Named;
import javax.inject.Singleton;
import org.apache.maven.AbstractMavenLifecycleParticipant;
import org.apache.maven.MavenExecutionException;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;

@Named("konfig")
@Singleton
public final class KonfigLifecycleParticipant extends AbstractMavenLifecycleParticipant {

    static final String GROUP_ID = "io.github.emuggie";
    static final String PLUGIN_KEY = GROUP_ID + ":konfig-maven-plugin";
    static final String RUNTIME_ARTIFACT_ID = "konfig-runtime";
    static final String COMPILER_PLUGIN_KEY = "org.apache.maven.plugins:maven-compiler-plugin";
    static final String PREPARE_GOAL = "prepare";
    static final String MAIN_COMPILE_EXECUTION = "default-compile";

    @Override
    public void afterProjectsRead(MavenSession session) throws MavenExecutionException {
        for (MavenProject project : session.getProjects()) {
            configure(project);
        }
    }

    static void configure(MavenProject project) throws MavenExecutionException {
        Plugin konfig = project.getPlugin(PLUGIN_KEY);
        if (konfig == null) {
            return;
        }
        addPrepareExecution(konfig);
        Plugin compiler = project.getPlugin(COMPILER_PLUGIN_KEY);
        if (compiler == null) {
            throw new MavenExecutionException(
                    "The Konfig Maven plugin requires maven-compiler-plugin", project.getFile());
        }
        configureMainCompile(compiler, konfig.getVersion());
    }

    private static void addPrepareExecution(Plugin konfig) {
        for (PluginExecution execution : konfig.getExecutions()) {
            if (execution.getGoals().contains(PREPARE_GOAL)) {
                return;
            }
        }
        PluginExecution execution = new PluginExecution();
        execution.setId("konfig-prepare");
        execution.setPhase("process-resources");
        execution.addGoal(PREPARE_GOAL);
        konfig.addExecution(execution);
        konfig.flushExecutionMap();
    }

    private static void configureMainCompile(Plugin compiler, String runtimeVersion) {
        PluginExecution mainCompile = compiler.getExecutionsAsMap().get(MAIN_COMPILE_EXECUTION);
        if (mainCompile == null) {
            mainCompile = new PluginExecution();
            mainCompile.setId(MAIN_COMPILE_EXECUTION);
            compiler.addExecution(mainCompile);
            compiler.flushExecutionMap();
        }
        Xpp3Dom configuration = mainCompile.getConfiguration() instanceof Xpp3Dom existing
                ? existing
                : new Xpp3Dom("configuration");
        Xpp3Dom compilerArgs = configuration.getChild("compilerArgs");
        if (compilerArgs == null) {
            compilerArgs = new Xpp3Dom("compilerArgs");
            compilerArgs.setAttribute("combine.children", "append");
            configuration.addChild(compilerArgs);
        }
        addArgument(compilerArgs, "-A" + KonfigPrepareMojo.SPECS_OUTPUT_PROPERTY
                + "=${" + KonfigPrepareMojo.SPECS_OUTPUT_PROPERTY + "}");
        addArgument(compilerArgs, "-A" + KonfigPrepareMojo.SPECS_CLASSPATH_PROPERTY
                + "=${" + KonfigPrepareMojo.SPECS_CLASSPATH_PROPERTY + "}");
        addProcessorPath(configuration, runtimeVersion);
        if (!hasChild(configuration, "proc") && !hasChild(compiler.getConfiguration(), "proc")) {
            Xpp3Dom proc = new Xpp3Dom("proc");
            proc.setValue("full");
            configuration.addChild(proc);
        }
        mainCompile.setConfiguration(configuration);
    }

    private static void addProcessorPath(Xpp3Dom configuration, String runtimeVersion) {
        Xpp3Dom paths = configuration.getChild("annotationProcessorPaths");
        if (paths == null) {
            paths = new Xpp3Dom("annotationProcessorPaths");
            paths.setAttribute("combine.children", "append");
            configuration.addChild(paths);
        }
        for (Xpp3Dom path : paths.getChildren("path")) {
            if (hasValue(path, "groupId", GROUP_ID) && hasValue(path, "artifactId", RUNTIME_ARTIFACT_ID)) {
                return;
            }
        }
        Xpp3Dom path = new Xpp3Dom("path");
        path.addChild(element("groupId", GROUP_ID));
        path.addChild(element("artifactId", RUNTIME_ARTIFACT_ID));
        path.addChild(element("version", runtimeVersion));
        paths.addChild(path);
    }

    private static boolean hasValue(Xpp3Dom parent, String name, String value) {
        Xpp3Dom child = parent.getChild(name);
        return child != null && value.equals(child.getValue());
    }

    private static Xpp3Dom element(String name, String value) {
        Xpp3Dom element = new Xpp3Dom(name);
        element.setValue(value);
        return element;
    }

    private static void addArgument(Xpp3Dom compilerArgs, String value) {
        for (Xpp3Dom argument : compilerArgs.getChildren("arg")) {
            if (value.equals(argument.getValue())) {
                return;
            }
        }
        Xpp3Dom argument = new Xpp3Dom("arg");
        argument.setValue(value);
        compilerArgs.addChild(argument);
    }

    private static boolean hasChild(Object configuration, String name) {
        return configuration instanceof Xpp3Dom dom && dom.getChild(name) != null;
    }
}
