package ytloom.gradle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.gradle.api.GradleException;
import ytloom.gradle.mappings.MappingsBuild;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the newest {@code <version>+build.<N>} release through GitHub's REST API (unauthenticated unless a token is set). */
public final class LatestBuildResolver {
	public static final URI DEFAULT_API = URI.create("https://api.github.com");
	private static final int MAX_PAGES = 20;

	private final URI api;
	private final String token;

	public LatestBuildResolver(URI api, String token) {
		this.api = api;
		this.token = token;
	}

	public MappingsBuild latest(String repository, String compileVersion) {
		Pattern tag = Pattern.compile(Pattern.quote(compileVersion) + "\\+build\\.(\\d+)");
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
		int best = -1;
		for (int page = 1; page <= MAX_PAGES; page++) {
			JsonArray releases = fetch(client, repository, page);
			if (releases.isEmpty()) break;
			for (JsonElement release : releases) {
				JsonElement name = release.getAsJsonObject().get("tag_name");
				if (name == null) continue;
				Matcher m = tag.matcher(name.getAsString());
				if (m.matches()) best = Math.max(best, Integer.parseInt(m.group(1)));
			}
		}
		if (best < 0) {
			throw new GradleException("No mappings release for YouTube " + compileVersion + " in " + repository
					+ " (no tag " + compileVersion + "+build.<N>)");
		}
		return new MappingsBuild(compileVersion, Integer.toString(best));
	}

	private JsonArray fetch(HttpClient client, String repository, int page) {
		URI uri = URI.create(api.toString().replaceAll("/+$", "") + "/repos/" + repository + "/releases?per_page=100&page=" + page);
		HttpRequest.Builder request = HttpRequest.newBuilder(uri)
				.timeout(Duration.ofSeconds(30))
				.header("Accept", "application/vnd.github+json");
		if (token != null && !token.isBlank()) request.header("Authorization", "Bearer " + token);
		try {
			HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new GradleException("Listing releases of " + repository + " failed: HTTP " + response.statusCode()
						+ " from " + uri + (response.statusCode() == 404 ? " (private repository? set ytLoom.githubToken)" : ""));
			}
			return JsonParser.parseString(response.body()).getAsJsonArray();
		} catch (IOException e) {
			throw new GradleException("Could not list releases of " + repository + " at " + uri + ": " + e
					+ ". Pin ytLoom.mappings or keep yt-loom.lock to build offline.", e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new GradleException("Interrupted while listing releases of " + repository, e);
		}
	}
}
