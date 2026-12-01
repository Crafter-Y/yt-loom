package ytloom.gradle;

import org.gradle.api.Project;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import ytloom.gradle.apk.ApkVerifier;
import ytloom.gradle.apk.Md5Cache;
import ytloom.gradle.jar.NamedJarCache;
import ytloom.gradle.mappings.LocalMappingsSource;
import ytloom.gradle.mappings.MappingsCache;
import ytloom.gradle.mappings.MavenMappingsSource;
import ytloom.gradle.mappings.MappingsBuild;
import ytloom.gradle.mappings.MappingsSource;
import ytloom.gradle.mappings.ReleaseFiles;

import java.net.URI;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class YtLoomSetup {
	private YtLoomSetup() {
	}

	public static ResolvedMappings run(Project project, YtLoomExtension extension) {
		List<String> versions = extension.getVersions().get();
		String compileVersion = extension.getCompileVersion().get();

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
			build = pinned != null ? pinned : latest(project, maven);
		}
		ReleaseFiles files = source.fetch(build, compileVersion, versions);

		Path cacheRoot = YtLoomPlugin.cacheRoot(project);
		MappingsCache mappingsCache = new MappingsCache(cacheRoot);
		Path named = mappingsCache.unpack(files.named());
		Map<String, Path> snapshots = new LinkedHashMap<>();
		files.intermediaryByVersion().forEach((version, gz) -> snapshots.put(version, mappingsCache.unpack(gz)));
		Path merged = mappingsCache.merged(named, snapshots.get(compileVersion));

		Path apkDir = extension.getApkDir().get().getAsFile().toPath();
		Md5Cache md5Cache = new Md5Cache(cacheRoot);
		Map<String, Path> apks = new LinkedHashMap<>();
		for (String version : versions) {
			apks.put(version, ApkVerifier.verify(apkDir, version, files.metadata().apkMd5ByVersion().get(version), md5Cache));
		}

		NamedJarCache cache = new NamedJarCache(cacheRoot, project.getLogger()::lifecycle);
		Path namedJar = cache.get(compileVersion, files.metadata().apkMd5ByVersion().get(compileVersion).toLowerCase(),
				apks.get(compileVersion), merged);

		String notation = repository.install(namedJar, compileVersion, NamedJarCache.mappingsHash(merged));
		project.getDependencies().add("compileOnly", notation);

		project.getDependencies().add("compileOnly", repository.installModule(LocalModuleRepository.GROUP, "api",
				EmbeddedJars.pluginVersion(), EmbeddedJars.extract(cacheRoot, EmbeddedJars.API),
				EmbeddedJars.extract(cacheRoot, EmbeddedJars.API_SOURCES)));

		Path androidJar = AndroidSdk.androidJar(project, extension.getCompileSdk().get());
		project.getDependencies().add("compileOnly", project.files(androidJar.toFile()));

		return new ResolvedMappings(compileVersion, build, merged, named, Map.copyOf(snapshots), Map.copyOf(apks),
				files.metadata().apkMd5ByVersion(), namedJar, androidJar);
	}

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

	private static MappingsBuild latest(Project project, MavenMappingsSource maven) {
		MappingsBuild latest = maven.latest(refreshRequested(project));
		project.getLogger().info("yt-loom: newest mappings release is {}", latest);
		return latest;
	}

	private static boolean refreshRequested(Project project) {
		return project.getGradle().getStartParameter().getTaskNames().stream()
				.anyMatch(name -> name.equals("refreshMappings") || name.endsWith(":refreshMappings"));
	}
}
