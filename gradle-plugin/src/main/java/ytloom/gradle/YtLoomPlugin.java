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

		project.getTasks().register("refreshMappings", RefreshMappingsTask.class, task -> {
			task.getRepository().set(extension.getMappingsRepository());
			task.getCompileVersion().set(extension.getCompileVersion());
			task.getPinnedMappings().set(extension.getMappings());
			task.getLocalSource().set(extension.getMappingsSource().map(dir -> true).orElse(false));
			task.getApi().set(project.getProviders().gradleProperty("ytLoom.githubApi")
					.orElse(LatestBuildResolver.DEFAULT_API.toString()));
			task.getToken().set(project.getProviders().gradleProperty("ytLoom.githubToken"));
			task.getLockFile().set(project.getLayout().getProjectDirectory().file(MappingsLock.FILE_NAME));
		});

		project.afterEvaluate(p -> {
			YtLoomExtension.validate(extension);
			extension.getResolved().set(YtLoomSetup.run(p, extension));
			extension.getResolved().finalizeValue();
		});
	}
}
