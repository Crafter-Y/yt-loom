package ytloom.gradle.patch;

import org.gradle.api.GradleException;
import org.gradle.api.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Properties;
import java.util.jar.JarFile;

public record PatcherCli(String id, String displayName, String repository, String assetPrefix, String version,
		String sha256, String patcherVersion, boolean bypassVerification) {
	public static final PatcherCli REVANCED;
	public static final PatcherCli MORPHE;

	static {
		Properties info = new Properties();
		try (InputStream in = PatcherCli.class.getClassLoader().getResourceAsStream("ytloom/embedded/patchers.properties")) {
			if (in == null) throw new IllegalStateException("yt-loom plugin is missing its resource ytloom/embedded/patchers.properties");
			info.load(in);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		REVANCED = new PatcherCli("revanced", "ReVanced", "ReVanced/revanced-cli", "revanced-cli",
				info.getProperty("revanced_cli_version"), info.getProperty("revanced_cli_sha256"),
				info.getProperty("revanced_patcher_version"), true);
		MORPHE = new PatcherCli("morphe", "Morphe", "MorpheApp/morphe-desktop", "morphe-desktop",
				info.getProperty("morphe_cli_version"), info.getProperty("morphe_cli_sha256"),
				info.getProperty("morphe_patcher_version"), false);
	}

	public String jarName() {
		return assetPrefix + "-" + version + "-all.jar";
	}

	public URI downloadUri() {
		return URI.create("https://github.com/" + repository + "/releases/download/v" + version + "/" + jarName());
	}

	public Path ensureJar(Path patchersDir, boolean offline, Logger logger) {
		Path jar = patchersDir.resolve(id).resolve(jarName());
		if (Files.isRegularFile(jar)) return jar;
		if (offline) {
			throw new GradleException("The " + displayName + " CLI " + version + " is not downloaded yet (" + jar
					+ "), and Gradle runs offline. Run once without --offline.");
		}
		logger.lifecycle("Downloading the {} CLI {} from {}", displayName, version, downloadUri());
		try {
			Files.createDirectories(jar.getParent());
			Path tmp = Files.createTempFile(jar.getParent(), jarName(), ".tmp");
			try {
				String actual = download(tmp);
				if (!actual.equalsIgnoreCase(sha256)) {
					throw new GradleException("The " + displayName + " CLI from " + downloadUri() + " has SHA-256 " + actual
							+ ", expected " + sha256 + "; it is not the release this yt-loom was tested with");
				}
				try {
					Files.move(tmp, jar, StandardCopyOption.ATOMIC_MOVE);
				} catch (AtomicMoveNotSupportedException e) {
					Files.move(tmp, jar);
				} catch (IOException e) {
					if (!Files.isRegularFile(jar)) throw e;
				}
			} finally {
				Files.deleteIfExists(tmp);
			}
		} catch (IOException e) {
			throw new GradleException("Could not download the " + displayName + " CLI from " + downloadUri() + ": " + e.getMessage(), e);
		}
		return jar;
	}

	private String download(Path target) throws IOException {
		HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
		HttpResponse<InputStream> response;
		try {
			response = client.send(HttpRequest.newBuilder(downloadUri()).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted", e);
		}
		try (InputStream body = response.body()) {
			if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			try (DigestInputStream in = new DigestInputStream(body, digest)) {
				Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public static String mainClass(Path jar) {
		try (JarFile file = new JarFile(jar.toFile())) {
			String main = file.getManifest() == null ? null : file.getManifest().getMainAttributes().getValue("Main-Class");
			if (main == null) throw new GradleException(jar + " names no Main-Class in its manifest");
			return main;
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read " + jar, e);
		}
	}
}
