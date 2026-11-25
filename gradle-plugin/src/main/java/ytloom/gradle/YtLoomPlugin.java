package ytloom.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.compile.JavaCompile;
import ytloom.build.bundle.BackendSpec;
import ytloom.build.ext.ProjectPrefix;
import ytloom.gradle.patch.PatcherCli;

import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Puts a named YouTube jar on the compile classpath (docs/01) and registers the bundle tasks (docs/02, docs/03). */
public class YtLoomPlugin implements Plugin<Project> {
	@Override
	public void apply(Project project) {
		project.getPluginManager().apply(JavaPlugin.class);
		YtLoomExtension extension = project.getExtensions().create("ytLoom", YtLoomExtension.class);
		extension.getApkDir().convention(project.getLayout().getProjectDirectory());
		extension.getPatchOutputDir().convention(extension.getApkDir());
		// Resource transforms run inside the patchers, which load Java 17 class files at most; extension code runs on
		// Android, which lacks newer JDK APIs.
		project.getTasks().named(JavaPlugin.COMPILE_JAVA_TASK_NAME, JavaCompile.class,
				task -> task.getOptions().getRelease().convention(17));
		extension.getResourcePrefix().convention(YtLoomExtension.defaultResourcePrefix(project.getName()));

		project.getTasks().register("refreshMappings", RefreshMappingsTask.class, task -> {
			task.getPinnedMappings().set(extension.getMappings());
			task.getLocalSource().set(extension.getMappingsSource().map(dir -> true).orElse(false));
			task.getResolvedBuild().set(extension.getResolved().map(resolved -> resolved.mappingsBuild().toString()));
		});

		registerMixinTasks(project, extension);

		project.afterEvaluate(p -> {
			YtLoomExtension.validate(extension);
			extension.getResolved().set(YtLoomSetup.run(p, extension));
			extension.getResolved().finalizeValue();
		});
	}

	private static void registerMixinTasks(Project project, YtLoomExtension extension) {
		Path cacheRoot = cacheRoot(project);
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
			task.getApkMd5s().set(resolved.map(ResolvedMappings::apkMd5ByVersion));
			task.getVersionFiles().from(task.getSnapshots().map(Map::values), task.getApks().map(Map::values));
			task.getVersions().set(extension.getVersions());
			task.getCompileVersion().set(extension.getCompileVersion());
			task.getPrefixId().set(prefixId);
			task.getProjectName().set(project.getName());
			task.getProjectDescription().set(project.provider(project::getDescription));
			Directory resDir = project.getLayout().getProjectDirectory().dir("src/main/res");
			task.getResDir().set(project.provider(() -> resDir.getAsFile().isDirectory() ? resDir : null));
			task.getResourcePrefix().set(extension.getResourcePrefix());
			task.getAapt2().fileProvider(resolved.map(r -> resDir.getAsFile().isDirectory()
					? AndroidSdk.aapt2(project, r.androidJar(), cacheRoot).toFile() : null));
			task.getResourceCacheDir().set(cacheRoot.resolve("resources").toFile());
			task.getOutputDir().set(project.getLayout().getBuildDirectory().dir("yt-loom/data"));
			task.getWarningsFile().set(project.getLayout().getBuildDirectory().file("yt-loom/warnings.txt"));
		});
		TaskProvider<ReportLoomWarningsTask> warnings = project.getTasks().register("reportLoomWarnings",
				ReportLoomWarningsTask.class, task -> task.getWarningsFile().set(data.flatMap(BuildLoomDataTask::getWarningsFile)));
		data.configure(task -> task.finalizedBy(warnings));

		TaskProvider<GenerateBundleTask> revanced = registerBundleTask(project, "generateRevancedPatch", BackendSpec.REVANCED,
				PatcherCli.REVANCED.patcherVersion(), EmbeddedJars.RUNTIME_REVANCED, cacheRoot, data, prefixId);
		TaskProvider<GenerateBundleTask> morphe = registerBundleTask(project, "generateMorphePatch", BackendSpec.MORPHE,
				PatcherCli.MORPHE.patcherVersion(), EmbeddedJars.RUNTIME_MORPHE, cacheRoot, data, prefixId);
		registerPatchTask(project, extension, "patchRevanced", PatcherCli.REVANCED, revanced, extension.getRevancedKeystore());
		registerPatchTask(project, extension, "patchMorphe", PatcherCli.MORPHE, morphe, extension.getMorpheKeystore());
	}

	private static void registerPatchTask(Project project, YtLoomExtension extension, String name, PatcherCli cli,
			TaskProvider<GenerateBundleTask> bundle, RegularFileProperty keystore) {
		Provider<ResolvedMappings> resolved = extension.getResolved();
		project.getTasks().register(name, PatchApkTask.class, task -> {
			task.setGroup("yt-loom");
			task.setDescription("Patches a YouTube APK with this project's bundle using the " + cli.displayName() + " CLI "
					+ cli.version() + "; --youtube-version picks the version, --args passes arguments to the CLI.");
			task.getPatcher().set(cli.id());
			task.getBundle().set(bundle.flatMap(GenerateBundleTask::getOutputFile));
			task.dependsOn(bundle);
			task.getApks().set(resolved.map(r -> files(r.apkByVersion())));
			task.getYoutubeVersion().convention(extension.getCompileVersion());
			task.getOutputDir().set(extension.getPatchOutputDir());
			task.getProjectName().set(project.getName());
			task.getKeystore().set(keystore);
			task.getPatchersDir().set(project.getProviders().gradleProperty("ytLoom.patchersDir")
					.map(dir -> project.getLayout().getProjectDirectory().dir(dir))
					.orElse(project.getLayout().dir(project.provider(() -> patchersDir(project).toFile()))));
			task.getPatcherTempDir().set(project.getLayout().getBuildDirectory().dir("tmp/" + name));
			task.getOffline().set(project.getGradle().getStartParameter().isOffline());
		});
	}

	/**
	 * Where the patcher CLIs are kept: {@code <gradleUserHome>/yt-loom/patchers}, outside Gradle's caches, since Morphe
	 * keeps its default keystore next to its jar.
	 */
	static Path patchersDir(Project project) {
		return project.getGradle().getGradleUserHomeDir().toPath().resolve("yt-loom").resolve("patchers");
	}

	private static TaskProvider<GenerateBundleTask> registerBundleTask(Project project, String name, BackendSpec backend,
			String patcherVersion, String runtimeModule, Path cacheRoot, TaskProvider<BuildLoomDataTask> data,
			Provider<String> prefixId) {
		return project.getTasks().register(name, GenerateBundleTask.class, task -> {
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

	/** yt-loom's global cache, shared by every project of the user: {@code <gradleUserHome>/caches/yt-loom}. */
	static Path cacheRoot(Project project) {
		return project.getGradle().getGradleUserHomeDir().toPath().resolve("caches").resolve("yt-loom");
	}

	private static Map<String, File> files(Map<String, Path> paths) {
		Map<String, File> files = new LinkedHashMap<>();
		paths.forEach((k, v) -> files.put(k, v.toFile()));
		return files;
	}
}
