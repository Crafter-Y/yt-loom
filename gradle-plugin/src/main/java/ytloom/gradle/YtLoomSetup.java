package ytloom.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import ytloom.gradle.apk.ApkVerifier;
import ytloom.gradle.apk.Md5Cache;
import ytloom.gradle.jar.NamedJarCache;
import ytloom.gradle.mappings.IvyMappingsSource;
import ytloom.gradle.mappings.LocalMappingsSource;
import ytloom.gradle.mappings.MappingsBuild;
import ytloom.gradle.mappings.MappingsSource;
import ytloom.gradle.mappings.ReleaseFiles;

import java.net.URI;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Configuration-time setup, as Loom does it: resolve the mappings release, verify every APK, build (or reuse) the
 * named jar of the compile version, and put it and {@code android.jar} on {@code compileOnly}. The expensive step is
 * cached globally, so later runs and IDE syncs only check files.
 */
public final class YtLoomSetup {
	private YtLoomSetup() {
	}

	public static ResolvedMappings run(Project project, YtLoomExtension extension) {
		List<String> versions = extension.getVersions().get();
		String compileVersion = extension.getCompileVersion().get();
		Path lockFile = project.getProjectDir().toPath().resolve(MappingsLock.FILE_NAME);

		// Repositories first: exclusive content may not change once any repository has resolved something.
		LocalModuleRepository repository =
				new LocalModuleRepository(project.getProjectDir().toPath().resolve(".gradle").resolve("yt-loom").resolve("repo"));
		project.getRepositories().exclusiveContent(content -> {
			MavenArtifactRepository maven = project.getRepositories().maven(repo -> {
				repo.setName("ytLoomNamedJars");
				repo.setUrl(repository.root().toUri());
			});
			content.forRepositories(maven);
			content.filter(filter -> filter.includeGroup(LocalModuleRepository.GROUP));
		});
		AndroidSdk.registerRepositories(project);

		// 1-2. Which build, from where.
		MappingsSource source;
		MappingsBuild build;
		MappingsBuild pinned = extension.getMappings().isPresent() ? MappingsBuild.parse(extension.getMappings().get()) : null;
		if (extension.getMappingsSource().isPresent()) {
			LocalMappingsSource local = new LocalMappingsSource(extension.getMappingsSource().get().getAsFile().toPath());
			source = local;
			build = pinned != null ? pinned : local.availableBuild();
		} else {
			source = new IvyMappingsSource(project, mappingsBaseUrl(project, extension));
			// The lock only holds while it names the compile version, and refreshMappings must be able to repair a lock
			// whose release is gone: setup runs before any task, so it re-resolves itself in both cases.
			Optional<MappingsBuild> locked = refreshRequested(project) ? Optional.empty()
					: MappingsLock.read(lockFile).filter(lockedBuild -> {
						if (lockedBuild.version().equals(compileVersion)) return true;
						project.getLogger().lifecycle("yt-loom: " + lockFile.getFileName() + " pins " + lockedBuild
								+ ", but the compile version is " + compileVersion + "; resolving again");
						return false;
					});
			build = pinned != null ? pinned : locked.orElseGet(() -> {
				MappingsBuild latest = latestResolver(project).latest(extension.getMappingsRepository().get(), compileVersion);
				MappingsLock.write(lockFile, latest);
				project.getLogger().lifecycle("yt-loom: resolved mappings " + latest + ", recorded in " + lockFile.getFileName());
				return latest;
			});
		}

		// 3. Fetch the release.
		ReleaseFiles files = source.fetch(build, versions);
		if (!files.metadata().compileVersion().equals(compileVersion)) {
			throw new GradleException("Mappings release " + build + " names YouTube " + files.metadata().compileVersion()
					+ ", but ytLoom.compileVersion is " + compileVersion + "; use a release of " + compileVersion);
		}

		// 4. Verify every configured APK.
		if (!extension.getApkDir().isPresent()) {
			throw new GradleException("ytLoom.apkDir is not set; point it at the folder with youtube-<version>.apk files");
		}
		Path apkDir = extension.getApkDir().get().getAsFile().toPath();
		Path cacheRoot = project.getGradle().getGradleUserHomeDir().toPath().resolve("caches").resolve("yt-loom");
		Md5Cache md5Cache = new Md5Cache(cacheRoot);
		Map<String, Path> apks = new LinkedHashMap<>();
		for (String version : versions) {
			apks.put(version, ApkVerifier.verify(apkDir, version, files.metadata().apkMd5ByVersion().get(version), md5Cache));
		}

		// 5. Named jar of the compile version only.
		NamedJarCache cache = new NamedJarCache(cacheRoot, project.getLogger()::lifecycle);
		Path namedJar = cache.get(compileVersion, files.metadata().apkMd5ByVersion().get(compileVersion).toLowerCase(),
				apks.get(compileVersion), files.merged());

		// 6. Expose it as a module (its repository was registered at the top).
		String notation = repository.install(namedJar, compileVersion, NamedJarCache.mappingsHash(files.merged()));
		project.getDependencies().add("compileOnly", notation);

		// The mixin api (annotations, CallbackInfo), shipped inside the plugin.
		project.getDependencies().add("compileOnly", repository.installModule(LocalModuleRepository.GROUP, "api",
				EmbeddedJars.pluginVersion(), EmbeddedJars.extract(cacheRoot, EmbeddedJars.API)));

		// 7. Android platform classes: the SDK's android.jar, or android-all from Maven Central without an SDK.
		Path androidJar = AndroidSdk.androidJar(project, extension.getCompileSdk().get());
		project.getDependencies().add("compileOnly", project.files(androidJar.toFile()));

		return new ResolvedMappings(compileVersion, build, files.merged(), files.named(),
				Map.copyOf(files.intermediaryByVersion()), Map.copyOf(apks), namedJar, androidJar);
	}

	private static boolean refreshRequested(Project project) {
		return project.getGradle().getStartParameter().getTaskNames().stream()
				.anyMatch(name -> name.equals("refreshMappings") || name.endsWith(":refreshMappings"));
	}

	static URI mappingsBaseUrl(Project project, YtLoomExtension extension) {
		String override = project.getProviders().gradleProperty("ytLoom.mappingsBaseUrl").getOrNull();
		if (override != null) return URI.create(override.endsWith("/") ? override : override + "/");
		return IvyMappingsSource.githubReleases(extension.getMappingsRepository().get());
	}

	static LatestBuildResolver latestResolver(Project project) {
		String api = project.getProviders().gradleProperty("ytLoom.githubApi").getOrNull();
		String token = project.getProviders().gradleProperty("ytLoom.githubToken").getOrNull();
		return new LatestBuildResolver(api != null ? URI.create(api) : LatestBuildResolver.DEFAULT_API, token);
	}
}
