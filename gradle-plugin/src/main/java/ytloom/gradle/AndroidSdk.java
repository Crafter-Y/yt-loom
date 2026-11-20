package ytloom.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import ytloom.build.res.Aapt2;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The Android platform classes and aapt2. Both come from the local Android SDK when there is one, found the way
 * Android builds look for it; without an SDK they come from Maven: Robolectric's {@code android-all} (the platform
 * built from source, Maven Central) and Google's {@code aapt2} artifact (Google's Maven, as the Android Gradle plugin
 * uses it). So developers need no Android SDK.
 */
public final class AndroidSdk {
	/** android-all builds per API level. */
	static final Map<Integer, String> ANDROID_ALL = Map.of(
			33, "13-robolectric-9030017",
			34, "14-robolectric-10818077",
			35, "15-robolectric-12650502",
			36, "16-robolectric-13921718");
	static final String AAPT2_VERSION = "8.13.2-14304508";

	private AndroidSdk() {
	}

	/** Registers the two Maven repositories, each only for its one module. Call before anything resolves. */
	static void registerRepositories(Project project) {
		project.getRepositories().exclusiveContent(content -> {
			MavenArtifactRepository maven = project.getRepositories().maven(repo -> {
				repo.setName("ytLoomAndroidAll");
				// Only the jar matters; android-all's POM names a parent POM this exclusive repository cannot serve.
				repo.metadataSources(sources -> sources.artifact());
				repo.setUrl("https://repo.maven.apache.org/maven2/");
			});
			content.forRepositories(maven);
			content.filter(filter -> filter.includeModule("org.robolectric", "android-all"));
		});
		project.getRepositories().exclusiveContent(content -> {
			MavenArtifactRepository google = project.getRepositories().maven(repo -> {
				repo.setName("ytLoomAapt2");
				repo.metadataSources(sources -> sources.artifact());
				repo.setUrl("https://dl.google.com/dl/android/maven2/");
			});
			content.forRepositories(google);
			content.filter(filter -> filter.includeModule("com.android.tools.build", "aapt2"));
		});
	}

	/** {@code android.jar} of the SDK, or {@code android-all} from Maven Central when no SDK has the platform. */
	public static Path androidJar(Project project, int compileSdk) {
		Optional<Path> sdk = sdkAndroidJar(project, compileSdk);
		if (sdk.isPresent()) return sdk.get();
		String version = ANDROID_ALL.get(compileSdk);
		if (version == null) {
			throw new GradleException("No Android SDK with platform " + compileSdk + " found, and yt-loom knows no android-all"
					+ " build for it (known: " + ANDROID_ALL.keySet() + "). Install it with: sdkmanager \"platforms;android-"
					+ compileSdk + "\" (or set ytLoom.compileSdk)");
		}
		project.getLogger().info("yt-loom: no Android SDK found, using org.robolectric:android-all:" + version);
		return resolve(project, "org.robolectric:android-all:" + version);
	}

	/**
	 * The SDK's {@code platforms/android-<N>/android.jar}. An explicit {@code ytLoom.androidSdk} must have it; the other
	 * places ({@code local.properties} {@code sdk.dir}, {@code ANDROID_HOME}, {@code ANDROID_SDK_ROOT}) are only used
	 * when they do.
	 */
	static Optional<Path> sdkAndroidJar(Project project, int compileSdk) {
		String relative = "platforms/android-" + compileSdk + "/android.jar";
		String property = project.getProviders().gradleProperty("ytLoom.androidSdk").getOrNull();
		if (property != null && !property.isBlank()) {
			Path jar = Path.of(property).resolve(relative);
			if (Files.isRegularFile(jar)) return Optional.of(jar);
			throw new GradleException("Android SDK platform " + compileSdk + " not found in ytLoom.androidSdk: " + jar
					+ " missing. Install it with: sdkmanager \"platforms;android-" + compileSdk + "\", or remove"
					+ " ytLoom.androidSdk to use the platform classes from Maven Central");
		}
		List<String> candidates = new ArrayList<>();
		candidates.add(localPropertiesSdk(project));
		candidates.add(project.getProviders().environmentVariable("ANDROID_HOME").getOrNull());
		candidates.add(project.getProviders().environmentVariable("ANDROID_SDK_ROOT").getOrNull());
		for (String candidate : candidates) {
			if (candidate == null || candidate.isBlank()) continue;
			Path jar = Path.of(candidate).resolve(relative);
			if (Files.isRegularFile(jar)) return Optional.of(jar);
		}
		return Optional.empty();
	}

	/**
	 * aapt2 of the SDK that {@code androidJar} belongs to, or Google's aapt2 artifact, unpacked under
	 * {@code cacheRoot}.
	 */
	static Path aapt2(Project project, Path androidJar, Path cacheRoot) {
		Path buildTools = androidJar.toAbsolutePath().getParent().getParent().getParent().resolve("build-tools");
		if (androidJar.getFileName().toString().equals("android.jar") && Files.isDirectory(buildTools)) {
			try {
				return Aapt2.locate(androidJar);
			} catch (RuntimeException e) {
				// An SDK without build tools: fall back to Maven.
			}
		}
		String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
		String classifier = os.contains("win") ? "windows" : os.contains("mac") ? "osx" : "linux";
		String executable = classifier.equals("windows") ? "aapt2.exe" : "aapt2";
		Path target = cacheRoot.resolve("aapt2").resolve(AAPT2_VERSION + "-" + classifier).resolve(executable);
		if (Files.isRegularFile(target)) return target;
		Path jar = resolve(project, "com.android.tools.build:aapt2:" + AAPT2_VERSION + ":" + classifier);
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry entry = zip.getEntry(executable);
			if (entry == null) throw new GradleException(jar + " has no " + executable);
			Files.createDirectories(target.getParent());
			Path tmp = Files.createTempFile(target.getParent(), executable, ".tmp");
			try (InputStream in = zip.getInputStream(entry)) {
				Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
			}
			if (!tmp.toFile().setExecutable(true)) throw new IOException("Could not make " + tmp + " executable");
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			return target;
		} catch (IOException e) {
			throw new UncheckedIOException("Could not unpack aapt2 from " + jar, e);
		}
	}

	private static Path resolve(Project project, String notation) {
		Configuration configuration = project.getConfigurations().detachedConfiguration(project.getDependencies().create(notation));
		configuration.setTransitive(false);
		return configuration.getSingleFile().toPath();
	}

	private static String localPropertiesSdk(Project project) {
		Path file = project.getRootDir().toPath().resolve("local.properties");
		if (!Files.isRegularFile(file)) return null;
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(file)) {
			properties.load(reader);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read " + file, e);
		}
		return properties.getProperty("sdk.dir");
	}
}
