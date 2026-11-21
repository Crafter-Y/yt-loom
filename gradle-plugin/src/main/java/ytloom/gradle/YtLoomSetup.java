package ytloom.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import ytloom.gradle.apk.ApkVerifier;
import ytloom.gradle.apk.Md5Cache;
import ytloom.gradle.jar.NamedJarCache;
import ytloom.gradle.mappings.LocalMappingsSource;
import ytloom.gradle.mappings.MavenMappingsSource;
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

		// Repositories first: exclusive content may not change once any repository has resolved something.
		LocalModuleRepository repository =
				new LocalModuleRepository(project.getProjectDir().toPath().resolve(".gradle").resolve("yt-loom").resolve("repo"));
		registerRepositories(project, repository);

		MappingsSource source;
		MappingsBuild build;
		MappingsBuild pinned = extension.getMappings().isPresent() ? MappingsBuild.parse(extension.getMappings().get()) : null;
		if (extension.getMappingsSource().isPresent()) {
			LocalMappingsSource local = new LocalMappingsSource(extension.getMappingsSource().get().getAsFile().toPath());
			source = local;
			build = pinned != null ? pinned : local.availableBuild();
		} else {
			MavenMappingsSource maven = new MavenMappingsSource(project, URI.create(extension.getMappingsRepository().get()));
			source = maven;
			build = pinned != null ? pinned : lockedOrLatest(project, maven, compileVersion);
		}

		ReleaseFiles files = source.fetch(build, versions);
		if (!files.metadata().compileVersion().equals(compileVersion)) {
			throw new GradleException("Mappings release " + build + " names YouTube " + files.metadata().compileVersion()
					+ ", but ytLoom.compileVersion is " + compileVersion + "; use a release of " + compileVersion);
		}

		if (!extension.getApkDir().isPresent()) {
			throw new GradleException("ytLoom.apkDir is not set; point it at the folder with youtube-<version>.apk files");
		}
		Path apkDir = extension.getApkDir().get().getAsFile().toPath();
		Path cacheRoot = YtLoomPlugin.cacheRoot(project);
		Md5Cache md5Cache = new Md5Cache(cacheRoot);
		Map<String, Path> apks = new LinkedHashMap<>();
		for (String version : versions) {
			apks.put(version, ApkVerifier.verify(apkDir, version, files.metadata().apkMd5ByVersion().get(version), md5Cache));
		}

		// Only the compile version gets a named jar: several on the classpath would clash.
		NamedJarCache cache = new NamedJarCache(cacheRoot, project.getLogger()::lifecycle);
		Path namedJar = cache.get(compileVersion, files.metadata().apkMd5ByVersion().get(compileVersion).toLowerCase(),
				apks.get(compileVersion), files.merged());

		String notation = repository.install(namedJar, compileVersion, NamedJarCache.mappingsHash(files.merged()));
		project.getDependencies().add("compileOnly", notation);

		project.getDependencies().add("compileOnly", repository.installModule(LocalModuleRepository.GROUP, "api",
				EmbeddedJars.pluginVersion(), EmbeddedJars.extract(cacheRoot, EmbeddedJars.API)));

		Path androidJar = AndroidSdk.androidJar(project, extension.getCompileSdk().get());
		project.getDependencies().add("compileOnly", project.files(androidJar.toFile()));

		return new ResolvedMappings(compileVersion, build, files.merged(), files.named(),
				Map.copyOf(files.intermediaryByVersion()), Map.copyOf(apks), files.metadata().apkMd5ByVersion(), namedJar,
				androidJar);
	}

	/** The repository serving the named jar and api modules from {@code repository}, and those of the Android SDK. */
	private static void registerRepositories(Project project, LocalModuleRepository repository) {
		project.getRepositories().exclusiveContent(content -> {
			MavenArtifactRepository maven = project.getRepositories().maven(repo -> {
				repo.setName("ytLoomNamedJars");
				repo.setUrl(repository.root().toUri());
			});
			content.forRepositories(maven);
			content.filter(filter -> filter.includeGroup(LocalModuleRepository.GROUP));
		});
		AndroidSdk.registerRepositories(project);
	}

	/**
	 * The build {@code yt-loom.lock} pins, else the latest build of the compile version, then recorded in the lock. The
	 * lock only holds while it names the compile version, and refreshMappings must be able to repair a lock whose
	 * release is gone: setup runs before any task, so it re-resolves itself in both cases.
	 */
	private static MappingsBuild lockedOrLatest(Project project, MavenMappingsSource maven, String compileVersion) {
		Path lockFile = project.getProjectDir().toPath().resolve(MappingsLock.FILE_NAME);
		boolean refresh = refreshRequested(project);
		Optional<MappingsBuild> locked = refresh ? Optional.empty()
				: MappingsLock.read(lockFile).filter(lockedBuild -> {
					if (lockedBuild.version().equals(compileVersion)) return true;
					project.getLogger().lifecycle("yt-loom: " + lockFile.getFileName() + " pins " + lockedBuild
							+ ", but the compile version is " + compileVersion + "; resolving again");
					return false;
				});
		return locked.orElseGet(() -> {
			MappingsBuild latest = maven.latest(compileVersion, refresh);
			MappingsLock.write(lockFile, latest);
			project.getLogger().lifecycle("yt-loom: resolved mappings " + latest + ", recorded in " + lockFile.getFileName());
			return latest;
		});
	}

	private static boolean refreshRequested(Project project) {
		return project.getGradle().getStartParameter().getTaskNames().stream()
				.anyMatch(name -> name.equals("refreshMappings") || name.endsWith(":refreshMappings"));
	}
}
