package io.github.magicsleeve.konfig.maven;

import java.util.List;
import org.apache.maven.model.Build;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KonfigLifecycleParticipantTest {

    @Test
    void leavesProjectsWithoutKonfigUntouched() {
        MavenProject project = project(null);

        KonfigLifecycleParticipant.configure(project);

        assertNull(project.getPlugin(KonfigLifecycleParticipant.PLUGIN_KEY));
    }

    @Test
    void addsPrepareExecution() {
        MavenProject project = project(konfig());

        KonfigLifecycleParticipant.configure(project);

        PluginExecution prepare = project.getPlugin(KonfigLifecycleParticipant.PLUGIN_KEY).getExecutions().getFirst();
        assertEquals("process-resources", prepare.getPhase());
        assertEquals(List.of("prepare"), prepare.getGoals());
    }

    @Test
    void doesNotDuplicatePrepareExecutionOnRepeatedConfiguration() {
        MavenProject project = project(konfig());

        KonfigLifecycleParticipant.configure(project);
        KonfigLifecycleParticipant.configure(project);

        assertEquals(1, project.getPlugin(KonfigLifecycleParticipant.PLUGIN_KEY).getExecutions().size());
    }

    private static MavenProject project(Plugin plugin) {
        Model model = new Model();
        Build build = new Build();
        if (plugin != null) {
            build.addPlugin(plugin);
        }
        model.setBuild(build);
        return new MavenProject(model);
    }

    private static Plugin konfig() {
        Plugin plugin = new Plugin();
        plugin.setGroupId("io.github.magicsleeve");
        plugin.setArtifactId("konfig-maven-plugin");
        plugin.setVersion("1.2.3");
        return plugin;
    }
}
