package ytloom.gradle.mappings;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.ResolvedDependency;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;

import java.net.URI;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Mappings releases published by yt-re as the Maven module {@code com.github.Crafter-Y.yt-re:yt-mappings:<build>}: the
 * metadata is the main artifact ({@code .json}), the gzipped Tiny files are classifiers {@code named-<version>} and
 * {@code intermediary-<version>} ({@code .tiny.gz}). GitHub Packages needs a token even for public packages.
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
	public ReleaseMetadata metadata(MappingsBuild build) {
		ensureRepository();
		return ReleaseMetadata.read(resolve(build.toString(), null, "json"));
	}

	@Override
	public Path asset(MappingsBuild build, String classifier) {
		ensureRepository();
		return resolve(build.toString(), classifier, "tiny.gz");
	}

	/** The newest numbered release, else a local one; {@code fresh} skips Gradle's cache of version listings. */
	public MappingsBuild latest(boolean fresh) {
		ensureRepository();
		try {
			return latest(fresh, false);
		} catch (RuntimeException numbered) {
			try {
				return latest(fresh, true);
			} catch (RuntimeException e) {
				throw failure("No mappings release found", e);
			}
		}
	}

	private MappingsBuild latest(boolean fresh, boolean allowLocal) {
		Configuration configuration = configuration("+", null, "json");
		if (fresh) configuration.getResolutionStrategy().cacheDynamicVersionsFor(0, TimeUnit.SECONDS);
		if (!allowLocal) {
			configuration.getResolutionStrategy().getComponentSelection().all(selection -> {
				if (selection.getCandidate().getVersion().endsWith("+build.local")) selection.reject("local build");
			});
		}
		ResolvedDependency resolved = configuration.getResolvedConfiguration().getFirstLevelModuleDependencies().iterator().next();
		return MappingsBuild.parse(resolved.getModuleVersion());
	}

	private void ensureRepository() {
		if (project.getRepositories().findByName(REPOSITORY_NAME) != null) return;
		MavenArtifactRepository repository = project.getRepositories().maven(repo -> {
			repo.setName(REPOSITORY_NAME);
			repo.setUrl(url);
			repo.metadataSources(MavenArtifactRepository.MetadataSources::mavenPom);
			String token = token();
			if (token != null && isHttp()) {
				String user = property("ytLoom.githubUser", "gpr.user", "GITHUB_ACTOR");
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

	private String token() {
		return property("ytLoom.githubToken", "gpr.key", "GITHUB_TOKEN");
	}

	/** The first of two Gradle properties and an environment variable that is set. */
	private String property(String gradleProperty, String fallbackProperty, String environment) {
		String value = project.getProviders().gradleProperty(gradleProperty)
				.orElse(project.getProviders().gradleProperty(fallbackProperty))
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
		String hint = github && token() == null
				? " GitHub Packages needs a token even for public packages: set ytLoom.githubToken (and ytLoom.githubUser),"
				+ " or gpr.key (and gpr.user), in ~/.gradle/gradle.properties to a token with read:packages."
				: "";
		return new GradleException(message + " in " + url + ": " + e.getMessage() + "." + hint
				+ " Use --offline to build with what Gradle has cached.", e);
	}
}
