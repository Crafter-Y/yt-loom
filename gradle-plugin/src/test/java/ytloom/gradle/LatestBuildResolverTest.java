package ytloom.gradle;

import com.sun.net.httpserver.HttpServer;
import org.gradle.api.GradleException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ytloom.gradle.mappings.MappingsBuild;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LatestBuildResolverTest {
	private HttpServer server;
	private final List<String> requests = new ArrayList<>();

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/repos/Crafter-Y/yt-re/releases", exchange -> {
			String query = exchange.getRequestURI().getQuery();
			requests.add(query);
			String body = query.endsWith("&page=1")
							? "[{\"tag_name\":\"20.21.37+build.3\"},{\"tag_name\":\"20.21.37+build.12\"},{\"tag_name\":\"20.30.1+build.40\"}]"
							: "[]";
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		});
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private URI api() {
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
	}

	@Test
	void picksHighestBuild() {
		MappingsBuild latest = new LatestBuildResolver(api(), null).latest("Crafter-Y/yt-re", "20.21.37");
		assertEquals(MappingsBuild.parse("20.21.37+build.12"), latest);
	}

	@Test
	void noReleaseForVersion() {
		GradleException e = assertThrows(GradleException.class,
				() -> new LatestBuildResolver(api(), null).latest("Crafter-Y/yt-re", "20.40.45"));
		assertTrue(e.getMessage().contains("Crafter-Y/yt-re"), e.getMessage());
		assertTrue(e.getMessage().contains("20.40.45"), e.getMessage());
	}

	@Test
	void unreachableApiNamesRepository() {
		GradleException e = assertThrows(GradleException.class,
				() -> new LatestBuildResolver(URI.create("http://127.0.0.1:1"), null).latest("Crafter-Y/yt-re", "20.21.37"));
		assertTrue(e.getMessage().contains("Crafter-Y/yt-re"), e.getMessage());
	}
}
