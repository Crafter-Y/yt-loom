package ytloom.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.Project;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Finds {@code platforms/android-<N>/android.jar} of the local Android SDK, the way Android builds look for the SDK. */
public final class AndroidSdk {
	private AndroidSdk() {
	}

	public static Path androidJar(Project project, int compileSdk) {
		List<String[]> candidates = new ArrayList<>(); // {where, dir}
		String property = project.getProviders().gradleProperty("ytLoom.androidSdk").getOrNull();
		candidates.add(new String[]{"gradle property ytLoom.androidSdk", property});
		candidates.add(new String[]{"local.properties sdk.dir", localPropertiesSdk(project)});
		candidates.add(new String[]{"ANDROID_HOME", project.getProviders().environmentVariable("ANDROID_HOME").getOrNull()});
		candidates.add(new String[]{"ANDROID_SDK_ROOT", project.getProviders().environmentVariable("ANDROID_SDK_ROOT").getOrNull()});

		String relative = "platforms/android-" + compileSdk + "/android.jar";
		List<String> checked = new ArrayList<>();
		for (String[] candidate : candidates) {
			if (candidate[1] == null || candidate[1].isBlank()) {
				checked.add(candidate[0] + ": not set");
				continue;
			}
			Path jar = Path.of(candidate[1]).resolve(relative);
			if (Files.isRegularFile(jar)) return jar;
			checked.add(candidate[0] + ": " + jar + " missing");
		}
		throw new GradleException("Android SDK platform " + compileSdk + " not found. Checked:\n  - "
				+ String.join("\n  - ", checked)
				+ "\nInstall it with: sdkmanager \"platforms;android-" + compileSdk + "\" (or set ytLoom.compileSdk)");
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
