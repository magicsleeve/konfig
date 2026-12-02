package io.github.magicsleeve.konfig.maven;

import javax.inject.Named;
import javax.inject.Singleton;
import org.apache.maven.AbstractMavenLifecycleParticipant;
import org.apache.maven.MavenExecutionException;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.project.MavenProject;

@Named("konfig")
@Singleton
public final class KonfigLifecycleParticipant extends AbstractMavenLifecycleParticipant {

    static final String GROUP_ID = "io.github.magicsleeve";
    static final String PLUGIN_KEY = GROUP_ID + ":konfig-maven-plugin";
    static final String PREPARE_GOAL = "prepare";

    @Override
    public void afterProjectsRead(MavenSession session) throws MavenExecutionException {
        for (MavenProject project : session.getProjects()) {
            configure(project);
        }
    }

    static void configure(MavenProject project) {
        Plugin konfig = project.getPlugin(PLUGIN_KEY);
        if (konfig == null) {
            return;
        }
        addPrepareExecution(konfig);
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
}
