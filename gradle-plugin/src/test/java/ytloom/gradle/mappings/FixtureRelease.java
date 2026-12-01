package ytloom.gradle.mappings;

import ytloom.testing.ReleaseAssets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class FixtureRelease {
	static final String BUILD = "1.0.0+build.3";
	static final List<String> VERSIONS = List.of("1.0.0", "0.9.0");

	private FixtureRelease() {
	}

	static Path resource(String name) {
		try {
			return Path.of(FixtureRelease.class.getResource("/release/" + name).toURI());
		} catch (URISyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	static Path copyTo(Path target) {
		return write(target, BUILD);
	}

	static Path write(Path target, String build) {
		try {
			String named = Files.readString(resource("named-1.0.0.tiny"));
			Map<String, String> tiny = new LinkedHashMap<>();
			for (String version : VERSIONS) {
				tiny.put("named-" + version, named);
				tiny.put("intermediary-" + version, Files.readString(resource("intermediary-" + version + ".tiny")));
			}
			return ReleaseAssets.write(target, build,
					Map.of("1.0.0", "00000000000000000000000000000100", "0.9.0", "00000000000000000000000000000090"), tiny);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
