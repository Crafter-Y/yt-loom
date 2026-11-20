package ytloom.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import ytloom.build.bundle.BackendSpec;
import ytloom.build.ext.ProjectPrefix;
import ytloom.build.res.Aapt2;

import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Puts a named YouTube jar on the compile classpath; see docs/01-gradle-plugin.md. */
public class YtLoomPlugin implements Plugin<Project> {
	@Override
	public void apply(Project project) {
		project.getPluginManager().apply(JavaPlugin.class);
		YtLoomExtension extension = project.getExtensions().create("ytLoom", YtLoomExtension.class);
		extension.getResourcePrefix().convention(YtLoomExtension.defaultResourcePrefix(project.getName()));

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

		registerMixinTasks(project, extension);

		project.afterEvaluate(p -> {
			YtLoomExtension.validate(extension);
			extension.getResolved().set(YtLoomSetup.run(p, extension));
			extension.getResolved().finalizeValue();
		});
	}

	private static void registerMixinTasks(Project project, YtLoomExtension extension) {
		Path cacheRoot = project.getGradle().getGradleUserHomeDir().toPath().resolve("caches").resolve("yt-loom");
		Provider<ResolvedMappings> resolved = extension.getResolved();
		SourceSet main = project.getExtensions().getByType(JavaPluginExtension.class).getSourceSets()
				.getByName(SourceSet.MAIN_SOURCE_SET_NAME);
		Provider<String> prefixId = project.provider(() -> ProjectPrefix.of(String.valueOf(project.getGroup()), project.getName()).id());

		TaskProvider<BuildLoomDataTask> data = project.getTasks().register("buildLoomData", BuildLoomDataTask.class, task -> {
			task.getClassesDirs().from(main.getOutput().getClassesDirs());
			task.getRuntimeJars().from(main.getRuntimeClasspath().filter(File::isFile));
			task.getApiJar().from(project.provider(() -> EmbeddedJars.extract(cacheRoot, EmbeddedJars.API).toFile()));
			task.getNamedJar().from(resolved.map(r -> r.namedJar().toFile()));
			task.getAndroidJar().fileProvider(resolved.map(r -> r.androidJar().toFile()));
			task.getNamedMappings().fileProvider(resolved.map(r -> r.namedMappings().toFile()));
			task.getSnapshots().set(resolved.map(r -> files(r.intermediaryByVersion())));
			task.getApks().set(resolved.map(r -> files(r.apkByVersion())));
			task.getVersionFiles().from(task.getSnapshots().map(Map::values), task.getApks().map(Map::values));
			task.getVersions().set(extension.getVersions());
			task.getCompileVersion().set(extension.getCompileVersion());
			task.getPrefixId().set(prefixId);
			task.getProjectName().set(project.getName());
			task.getProjectDescription().set(project.provider(project::getDescription));
			Directory resDir = project.getLayout().getProjectDirectory().dir("src/main/res");
			task.getResDir().set(project.provider(() -> resDir.getAsFile().isDirectory() ? resDir : null));
			task.getResourcePrefix().set(extension.getResourcePrefix());
			task.getAapt2().fileProvider(resolved.map(r -> resDir.getAsFile().isDirectory() ? Aapt2.locate(r.androidJar()).toFile() : null));
			task.getResourceCacheDir().set(new File(project.getGradle().getGradleUserHomeDir(), "caches/yt-loom/resources"));
			task.getOutputDir().set(project.getLayout().getBuildDirectory().dir("yt-loom/data"));
			task.getWarningsFile().set(project.getLayout().getBuildDirectory().file("yt-loom/warnings.txt"));
		});
		TaskProvider<ReportLoomWarningsTask> warnings = project.getTasks().register("reportLoomWarnings",
				ReportLoomWarningsTask.class, task -> task.getWarningsFile().set(data.flatMap(BuildLoomDataTask::getWarningsFile)));
		data.configure(task -> task.finalizedBy(warnings));

		registerBundleTask(project, "generateRevancedPatch", BackendSpec.REVANCED, "22.0.1", EmbeddedJars.RUNTIME_REVANCED,
				cacheRoot, data, prefixId);
		registerBundleTask(project, "generateMorphePatch", BackendSpec.MORPHE, "1.14.0", EmbeddedJars.RUNTIME_MORPHE,
				cacheRoot, data, prefixId);
	}

	private static void registerBundleTask(Project project, String name, BackendSpec backend, String patcherVersion,
			String runtimeModule, Path cacheRoot, TaskProvider<BuildLoomDataTask> data, Provider<String> prefixId) {
		project.getTasks().register(name, GenerateBundleTask.class, task -> {
			task.setDescription("Writes the ." + backend.extension() + " patch bundle for " + backend.name().charAt(0)
					+ backend.name().substring(1).toLowerCase(Locale.ROOT) + ".");
			task.getDataDir().set(data.flatMap(BuildLoomDataTask::getOutputDir));
			task.getRuntimeJars().from(project.provider(() -> List.of(
					EmbeddedJars.extract(cacheRoot, EmbeddedJars.PATCH_RUNTIME).toFile(),
					EmbeddedJars.extract(cacheRoot, runtimeModule).toFile())));
			task.getApiJar().from(project.provider(() -> EmbeddedJars.extract(cacheRoot, EmbeddedJars.API).toFile()));
			task.getBackend().set(backend.name());
			task.getPrefixId().set(prefixId);
			task.getBundleName().set(project.getName());
			task.getBundleDescription().set(project.provider(project::getDescription));
			task.getBundleVersion().set(project.provider(() -> String.valueOf(project.getVersion())));
			task.getPatcherVersion().set(patcherVersion);
			task.getOutputFile().set(project.getLayout().getBuildDirectory().file(project.provider(
					() -> "libs/" + project.getName() + "-" + project.getVersion() + "." + backend.extension())));
		});
	}

	private static Map<String, File> files(Map<String, Path> paths) {
		Map<String, File> files = new LinkedHashMap<>();
		paths.forEach((k, v) -> files.put(k, v.toFile()));
		return files;
	}
}
