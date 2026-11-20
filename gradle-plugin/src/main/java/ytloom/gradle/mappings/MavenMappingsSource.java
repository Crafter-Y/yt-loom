package ytloom.gradle.mappings;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.ResolvedDependency;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;

import java.net.URI;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Mappings builds published by yt-re as the Maven module {@code com.github.Crafter-Y.yt-re:yt-mappings:<build>}: the
 * metadata is the main artifact ({@code .json}), the Tiny files are classifiers {@code mergedv2}, {@code v2} and
 * {@code intermediary-<version>}. GitHub Packages needs a token even for public packages.
 */
public final class MavenMappingsSource implements MappingsSource {
	public static final String GROUP = "com.github.Crafter-Y.yt-re";
	public static final String MODULE = "yt-mappings";
	public static final String GITHUB_PACKAGES = "https://maven.pkg.github.com/Crafter-Y/yt-re";
	private static final String REPOSITORY_NAME = "ytLoomMappings";

	private final Project project;
	private final URI url;

	public MavenMappingsSource(Project project, URI url) {
		this.project = project;
		this.url = url;
	}

	@Override
	public ReleaseFiles fetch(MappingsBuild build, Collection<String> versions) {
		ensureRepository();
		ReleaseMetadata metadata = ReleaseMetadata.read(resolve(build.toString(), null, "json"));
		MappingsSource.checkVersions(metadata, versions);
		Path merged = resolve(build.toString(), "mergedv2", "tiny");
		Path named = resolve(build.toString(), "v2", "tiny");
		Map<String, Path> intermediaries = new LinkedHashMap<>();
		for (String version : versions) {
			intermediaries.put(version, resolve(build.toString(), "intermediary-" + version, "tiny"));
		}
		return new ReleaseFiles(metadata, merged, named, Map.copyOf(intermediaries));
	}

	/** The newest {@code <compileVersion>+build.<N>}; {@code fresh} skips Gradle's cache of version listings. */
	public MappingsBuild latest(String compileVersion, boolean fresh) {
		ensureRepository();
		Configuration configuration = configuration(compileVersion + "+build.+", null, "json");
		if (fresh) configuration.getResolutionStrategy().cacheDynamicVersionsFor(0, TimeUnit.SECONDS);
		try {
			ResolvedDependency resolved = configuration.getResolvedConfiguration().getFirstLevelModuleDependencies().iterator().next();
			return MappingsBuild.parse(resolved.getModuleVersion());
		} catch (RuntimeException e) {
			throw failure("No mappings build of YouTube " + compileVersion + " found", e);
		}
	}

	private void ensureRepository() {
		if (project.getRepositories().findByName(REPOSITORY_NAME) != null) return;
		MavenArtifactRepository repository = project.getRepositories().maven(repo -> {
			repo.setName(REPOSITORY_NAME);
			repo.setUrl(url);
			repo.metadataSources(MavenArtifactRepository.MetadataSources::mavenPom);
			String token = property("ytLoom.githubToken", "GITHUB_TOKEN");
			if (token != null && isHttp()) {
				String user = property("ytLoom.githubUser", "GITHUB_ACTOR");
				repo.credentials(credentials -> {
					credentials.setUsername(user != null ? user : "yt-loom");
					credentials.setPassword(token);
				});
			}
		});
		project.getRepositories().exclusiveContent(content -> {
			content.forRepositories(repository);
			content.filter(filter -> filter.includeModule(GROUP, MODULE));
		});
	}

	private String property(String gradleProperty, String environment) {
		String value = project.getProviders().gradleProperty(gradleProperty)
				.orElse(project.getProviders().environmentVariable(environment)).getOrNull();
		return value == null || value.isBlank() ? null : value;
	}

	private boolean isHttp() {
		return "http".equals(url.getScheme()) || "https".equals(url.getScheme());
	}

	private Configuration configuration(String version, String classifier, String extension) {
		ExternalModuleDependency dependency = (ExternalModuleDependency) project.getDependencies().create(GROUP + ":" + MODULE + ":" + version);
		dependency.artifact(artifact -> {
			artifact.setName(MODULE);
			artifact.setClassifier(classifier);
			artifact.setType(extension);
			artifact.setExtension(extension);
		});
		Configuration configuration = project.getConfigurations().detachedConfiguration(dependency);
		configuration.setTransitive(false);
		return configuration;
	}

	private Path resolve(String build, String classifier, String extension) {
		Configuration configuration = configuration(build, classifier, extension);
		String file = MODULE + "-" + build + (classifier == null ? "" : "-" + classifier) + "." + extension;
		try {
			return configuration.getSingleFile().toPath();
		} catch (RuntimeException e) {
			throw failure("Could not download " + file + " of mappings build " + build, e);
		}
	}

	private GradleException failure(String message, RuntimeException e) {
		boolean github = url.toString().startsWith("https://maven.pkg.github.com/");
		String hint = github && property("ytLoom.githubToken", "GITHUB_TOKEN") == null
				? " GitHub Packages needs a token even for public packages: set ytLoom.githubToken (and ytLoom.githubUser)"
				+ " in ~/.gradle/gradle.properties to a token with read:packages."
				: "";
		return new GradleException(message + " in " + url + ": " + e.getMessage() + "." + hint
				+ " Pin ytLoom.mappings or keep yt-loom.lock to build offline.", e);
	}
}
