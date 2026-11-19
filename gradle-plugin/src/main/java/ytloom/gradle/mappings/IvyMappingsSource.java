package ytloom.gradle.mappings;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.repositories.IvyArtifactRepository;
import org.gradle.api.credentials.HttpHeaderCredentials;
import org.gradle.authentication.http.HttpHeaderAuthentication;

import java.net.URI;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Release assets downloaded through an Ivy repository whose base URL is GitHub's release download URL
 * ({@code https://github.com/<repo>/releases/download/}); Gradle caches them like any dependency.
 */
public final class IvyMappingsSource implements MappingsSource {
	static final String GROUP = "yt-re-mappings";
	static final String MODULE = "release";
	private static final String REPOSITORY_NAME = "ytLoomMappings";

	private final Project project;
	private final URI baseUrl;

	public IvyMappingsSource(Project project, URI baseUrl) {
		this.project = project;
		this.baseUrl = baseUrl;
	}

	public static URI githubReleases(String repository) {
		return URI.create("https://github.com/" + repository + "/releases/download/");
	}

	@Override
	public ReleaseFiles fetch(MappingsBuild build, Collection<String> versions) {
		ensureRepository();
		ReleaseMetadata metadata = ReleaseMetadata.read(resolve(build, MappingsSource.metadataName(build)));
		MappingsSource.checkVersions(metadata, versions);
		Path merged = resolve(build, MappingsSource.mergedName(build));
		Path named = resolve(build, MappingsSource.namedName(build));
		Map<String, Path> intermediaries = new LinkedHashMap<>();
		for (String version : versions) {
			intermediaries.put(version, resolve(build, MappingsSource.intermediaryName(version)));
		}
		return new ReleaseFiles(metadata, merged, named, Map.copyOf(intermediaries));
	}

	private void ensureRepository() {
		if (project.getRepositories().findByName(REPOSITORY_NAME) != null) return;
		IvyArtifactRepository repository = project.getRepositories().ivy(repo -> {
			repo.setName(REPOSITORY_NAME);
			repo.setUrl(baseUrl);
			repo.patternLayout(layout -> layout.artifact("[revision]/[artifact].[ext]"));
			repo.metadataSources(IvyArtifactRepository.MetadataSources::artifact);
			String token = project.getProviders().gradleProperty("ytLoom.githubToken").getOrNull();
			if (token != null && !token.isBlank()) {
				repo.credentials(HttpHeaderCredentials.class, credentials -> {
					credentials.setName("Authorization");
					credentials.setValue("token " + token);
				});
				repo.getAuthentication().create("header", HttpHeaderAuthentication.class);
			}
		});
		project.getRepositories().exclusiveContent(content -> {
			content.forRepositories(repository);
			content.filter(filter -> filter.includeGroup(GROUP));
		});
	}

	private Path resolve(MappingsBuild build, String fileName) {
		int dot = fileName.lastIndexOf('.');
		String name = fileName.substring(0, dot);
		String extension = fileName.substring(dot + 1);
		ExternalModuleDependency dependency =
				(ExternalModuleDependency) project.getDependencies().create(GROUP + ":" + MODULE + ":" + build);
		dependency.artifact(artifact -> {
			artifact.setName(name);
			artifact.setType(extension);
			artifact.setExtension(extension);
		});
		Configuration configuration = project.getConfigurations().detachedConfiguration(dependency);
		configuration.setTransitive(false);
		try {
			return configuration.getSingleFile().toPath();
		} catch (RuntimeException e) {
			throw new GradleException("Could not download " + fileName + " of mappings release " + build + " from "
					+ baseUrl + build + "/" + fileName + ": " + e.getMessage(), e);
		}
	}
}
