package ytloom.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPlugin;

/** Puts a named YouTube jar on the compile classpath; see docs/01-gradle-plugin.md. */
public class YtLoomPlugin implements Plugin<Project> {
	@Override
	public void apply(Project project) {
		project.getPluginManager().apply(JavaPlugin.class);
		YtLoomExtension extension = project.getExtensions().create("ytLoom", YtLoomExtension.class);
		project.afterEvaluate(p -> YtLoomExtension.validate(extension));
	}
}
